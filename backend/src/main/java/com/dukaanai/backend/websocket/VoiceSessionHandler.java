package com.dukaanai.backend.websocket;

import com.dukaanai.backend.dto.AiDtos.AiQueryResponse;
import com.dukaanai.backend.dto.AiDtos.NaturalSaleParseResponse;
import com.dukaanai.backend.dto.AiDtos.ParsedSaleItem;
import com.dukaanai.backend.security.JwtTokenProvider;
import com.dukaanai.backend.service.AIService;
import com.dukaanai.backend.service.AiQueryService;
import com.dukaanai.backend.service.VoiceBusinessTools;
import com.dukaanai.backend.service.VoiceBusinessTools.ToolExecutionResult;
import com.dukaanai.backend.websocket.GeminiToolDispatcher.DispatchResult;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ArrayNode;
import com.fasterxml.jackson.databind.node.ObjectNode;
import jakarta.annotation.PreDestroy;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;
import org.springframework.web.socket.*;
import org.springframework.web.socket.handler.TextWebSocketHandler;

import java.io.IOException;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.WebSocket;
import java.time.Duration;
import java.util.*;
import java.util.concurrent.*;

@Component
@RequiredArgsConstructor
@Slf4j
public class VoiceSessionHandler extends TextWebSocketHandler {

    private final JwtTokenProvider jwtTokenProvider;
    private final VoiceBusinessTools voiceBusinessTools;
    private final AIService aiService;
    private final AiQueryService aiQueryService;
    private final GeminiLiveToolRegistry geminiLiveToolRegistry;
    private final GeminiToolDispatcher geminiToolDispatcher;
    private final ObjectMapper objectMapper;

    @Value("${dukaanai.ai.provider:mock}")
    private String aiProvider;

    @Value("${dukaanai.ai.gemini.api-key:}")
    private String geminiApiKey;

    @Value("${dukaanai.ai.gemini.live-model:gemini-2.0-flash-exp}")
    private String geminiLiveModel;

    private final HttpClient geminiHttpClient = HttpClient.newBuilder()
            .connectTimeout(Duration.ofSeconds(10))
            .build();

    private final ExecutorService defaultToolExecutor = Executors.newFixedThreadPool(8, r -> {
        Thread t = new Thread(r, "gemini-tool-worker");
        t.setDaemon(true);
        return t;
    });

    private volatile Executor toolExecutor = defaultToolExecutor;

    // Active client sessions: sessionId -> ClientSessionContext
    private final Map<String, ClientSessionContext> activeSessions = new ConcurrentHashMap<>();

    static class ClientSessionContext {
        String shopId;
        String userId;
        String merchantName;
        WebSocketSession webSocketSession;
        volatile WebSocket geminiLiveSocket;
        List<String> vocabulary;
        final StringBuilder geminiFrameBuffer = new StringBuilder();
        volatile String lastTranscript;
        volatile boolean awaitingConfirmation;
        volatile String activeDraftId;
    }

    // Package-private for deterministic unit testing
    void setToolExecutor(Executor executor) {
        this.toolExecutor = executor;
    }

    // Package-private for unit testing configuration
    void configureGeminiSettings(String provider, String apiKey, String liveModel) {
        this.aiProvider = provider;
        this.geminiApiKey = apiKey;
        this.geminiLiveModel = liveModel;
    }

    @PreDestroy
    public void shutdown() {
        defaultToolExecutor.shutdownNow();
    }

    @Override
    public void afterConnectionEstablished(WebSocketSession session) throws Exception {
        URI uri = session.getUri();
        String query = uri != null ? uri.getQuery() : null;
        String token = extractTokenFromQuery(query);

        if (token == null || !jwtTokenProvider.validateToken(token)) {
            log.warn("Unauthorized WebSocket connection attempt: {}", session.getId());
            session.close(new CloseStatus(4001, "Unauthorized: Valid JWT required"));
            return;
        }

        String userId = jwtTokenProvider.getUserIdFromToken(token);
        String shopId = jwtTokenProvider.getShopIdFromToken(token);
        String merchantName = jwtTokenProvider.getFullNameFromToken(token);
        if (merchantName == null || merchantName.trim().isEmpty()) {
            merchantName = "Merchant";
        }
        if (shopId == null || shopId.trim().isEmpty()) {
            shopId = userId;
        }

        ClientSessionContext context = new ClientSessionContext();
        context.shopId = shopId;
        context.userId = userId;
        context.merchantName = merchantName;
        context.webSocketSession = session;

        // Fetch dynamic vocabulary from database
        context.vocabulary = voiceBusinessTools.getShopContextVocabulary(shopId);
        activeSessions.put(session.getId(), context);

        log.info("Voice session established for merchant: {} (shop: {}, session: {})", merchantName, shopId, session.getId());

        boolean geminiEnabled = isGeminiLiveConfigured();
        if (geminiEnabled) {
            initGeminiLiveConnection(context);
        }

        // Notify client that session is ready
        ObjectNode readyMsg = objectMapper.createObjectNode();
        readyMsg.put("type", "session_ready");
        readyMsg.put("shopId", shopId);
        readyMsg.put("merchantName", merchantName);
        readyMsg.put("model", geminiLiveModel);
        readyMsg.put("provider", geminiEnabled ? "gemini_live" : "offline_engine");
        ArrayNode vocabArr = readyMsg.putArray("vocabulary");
        context.vocabulary.forEach(vocabArr::add);

        sendMessage(session, readyMsg);
    }

    private boolean isGeminiLiveConfigured() {
        return "gemini".equalsIgnoreCase(aiProvider) && geminiApiKey != null && !geminiApiKey.trim().isEmpty();
    }

    @Override
    protected void handleTextMessage(WebSocketSession session, TextMessage message) throws Exception {
        ClientSessionContext ctx = activeSessions.get(session.getId());
        if (ctx == null) {
            return;
        }

        JsonNode node;
        try {
            node = objectMapper.readTree(message.getPayload());
        } catch (Exception e) {
            log.warn("Malformed WebSocket message from client {}: {}", session.getId(), e.getMessage());
            sendError(session, "MALFORMED_MESSAGE", "Invalid voice message format.");
            return;
        }

        String type = node.path("type").asText("");

        switch (type) {
            case "audio":
                String pcmBase64 = node.path("data").asText("");
                handleAudioChunk(ctx, pcmBase64);
                break;

            case "text_query":
                String text = node.path("text").asText("");
                String lang = node.path("language").asText("en");
                handleNaturalLanguageCommand(ctx, text, lang);
                break;

            case "confirm_sale":
                String draftId = node.path("draftId").asText("");
                handleSaleConfirmation(ctx, draftId);
                break;

            case "cancel_sale":
                String cancelDraftId = node.path("draftId").asText("");
                handleSaleCancellation(ctx, cancelDraftId);
                break;

            case "interrupt":
                log.info("Interruption signal received from client: {}", session.getId());
                if (!ctx.awaitingConfirmation) {
                    sendState(session, "LISTENING");
                }
                break;

            default:
                log.debug("Unknown voice message type: {}", type);
        }
    }

    private void handleAudioChunk(ClientSessionContext ctx, String pcmBase64) {
        if (pcmBase64.isEmpty()) return;

        WebSocket liveSocket = ctx.geminiLiveSocket;
        if (liveSocket != null) {
            try {
                ObjectNode livePayload = objectMapper.createObjectNode();
                ObjectNode realtimeInput = livePayload.putObject("realtimeInput");
                ArrayNode mediaChunks = realtimeInput.putArray("mediaChunks");
                ObjectNode chunk = mediaChunks.addObject();
                chunk.put("mimeType", "audio/pcm;rate=16000");
                chunk.put("data", pcmBase64);

                liveSocket.sendText(livePayload.toString(), true);
            } catch (Exception e) {
                log.warn("Failed to stream audio chunk to Gemini Live: {}", e.getMessage());
            }
        }
    }

    void handleNaturalLanguageCommand(ClientSessionContext ctx, String text, String language) throws IOException {
        if (text == null || text.trim().isEmpty()) return;

        ctx.lastTranscript = text.trim();
        ctx.awaitingConfirmation = false;
        sendState(ctx.webSocketSession, "PROCESSING");

        // Echo transcript back to user
        ObjectNode transNode = objectMapper.createObjectNode();
        transNode.put("type", "transcript");
        transNode.put("text", text);
        transNode.put("isFinal", true);
        sendMessage(ctx.webSocketSession, transNode);

        // If Gemini Live is active, send user turn via clientContent so it uses real function calling
        WebSocket liveSocket = ctx.geminiLiveSocket;
        if (liveSocket != null) {
            try {
                sendClientContentToGemini(liveSocket, text, language, true);
                return;
            } catch (Exception e) {
                log.warn("Failed to forward text_query to Gemini Live, using offline fallback: {}", e.getMessage());
            }
        }

        handleOfflineNaturalLanguageCommand(ctx, text, language);
    }

    private void sendClientContentToGemini(WebSocket liveSocket, String text, String language, boolean turnComplete) {
        ObjectNode root = objectMapper.createObjectNode();
        ObjectNode clientContent = root.putObject("clientContent");
        ArrayNode turns = clientContent.putArray("turns");
        ObjectNode turn = turns.addObject();
        turn.put("role", "user");
        ArrayNode parts = turn.putArray("parts");
        String promptText = (language != null && !language.trim().isEmpty() && !"en".equalsIgnoreCase(language))
                ? "[Preferred response language: " + language + "] " + text
                : text;
        parts.addObject().put("text", promptText);
        clientContent.put("turnComplete", turnComplete);

        liveSocket.sendText(root.toString(), true);
    }

    private void handleOfflineNaturalLanguageCommand(ClientSessionContext ctx, String text, String language) {
        String lower = text.toLowerCase(Locale.ROOT);

        if (isSaleIntent(lower)) {
            NaturalSaleParseResponse parsed = aiService.parseNaturalSale(text);

            List<Map<String, Object>> requestedItems = new ArrayList<>();
            if (parsed.getItems() != null && !parsed.getItems().isEmpty()) {
                for (ParsedSaleItem itm : parsed.getItems()) {
                    Map<String, Object> m = new HashMap<>();
                    m.put("name", itm.getName());
                    m.put("quantity", itm.getQuantity());
                    m.put("unit", itm.getUnit());
                    requestedItems.add(m);
                }
            }

            ToolExecutionResult calcResult = voiceBusinessTools.calculateSale(
                    ctx.shopId,
                    parsed.getCustomerName(),
                    requestedItems,
                    parsed.getPaymentMode(),
                    parsed.getAmountPaid(),
                    text
            );

            if (calcResult.isSuccess()) {
                ctx.awaitingConfirmation = true;
                if (calcResult.getData() instanceof Map<?, ?> data && data.get("draftId") != null) {
                    ctx.activeDraftId = String.valueOf(data.get("draftId"));
                }
                sendState(ctx.webSocketSession, "CONFIRMATION_REQUIRED");

                ObjectNode cardMsg = objectMapper.createObjectNode();
                cardMsg.put("type", "confirmation_card");
                cardMsg.put("spokenReply", calcResult.getMessage());
                cardMsg.set("data", objectMapper.valueToTree(calcResult.getData()));
                sendMessage(ctx.webSocketSession, cardMsg);
            } else {
                sendError(ctx.webSocketSession, calcResult.getErrorCode(), calcResult.getMessage());
            }
            return;
        }

        // Delegate non-sale inquiries to authoritative AiQueryService (no hardcoded Rice/Ramesh)
        AiQueryResponse queryResp = aiQueryService.executeQuery(ctx.shopId, text, language);
        sendState(ctx.webSocketSession, "SPEAKING");

        ObjectNode reply = objectMapper.createObjectNode();
        reply.put("type", "reply");
        reply.put("spokenReply", queryResp.getReply());
        if (queryResp.getData() != null) {
            reply.set("data", objectMapper.valueToTree(queryResp.getData()));
        }
        sendMessage(ctx.webSocketSession, reply);
    }

    private void handleSaleConfirmation(ClientSessionContext ctx, String draftId) {
        sendState(ctx.webSocketSession, "PROCESSING");
        ToolExecutionResult result = voiceBusinessTools.finalizeSale(ctx.shopId, ctx.userId, draftId);

        if (result.isSuccess()) {
            ctx.awaitingConfirmation = false;
            ctx.activeDraftId = null;

            ObjectNode resp = objectMapper.createObjectNode();
            resp.put("type", "sale_finalized");
            resp.put("spokenReply", result.getMessage());
            resp.set("data", objectMapper.valueToTree(result.getData()));
            sendMessage(ctx.webSocketSession, resp);

            WebSocket liveSocket = ctx.geminiLiveSocket;
            if (liveSocket != null && result.getData() instanceof Map<?, ?> data) {
                try {
                    String syncNote = "System notice: The shopkeeper confirmed draftId '" + draftId
                            + "' via UI button. Sale finalized with saleId '" + data.get("saleId")
                            + "' for ₹" + data.get("totalAmount") + ".";
                    sendClientContentToGemini(liveSocket, syncNote, "en", false);
                } catch (Exception e) {
                    log.debug("Could not sync UI sale confirmation to Gemini Live: {}", e.getMessage());
                }
            }
        } else {
            sendError(ctx.webSocketSession, result.getErrorCode(), result.getMessage());
        }
    }

    private void handleSaleCancellation(ClientSessionContext ctx, String draftId) {
        String targetDraftId = (draftId != null && !draftId.trim().isEmpty()) ? draftId.trim() : ctx.activeDraftId;
        voiceBusinessTools.cancelSaleDraft(ctx.shopId, targetDraftId);
        ctx.awaitingConfirmation = false;
        ctx.activeDraftId = null;

        sendState(ctx.webSocketSession, "READY");
        ObjectNode cancelNode = objectMapper.createObjectNode();
        cancelNode.put("type", "sale_cancelled");
        cancelNode.put("message", "Sale draft cancelled.");
        sendMessage(ctx.webSocketSession, cancelNode);
    }

    private void initGeminiLiveConnection(ClientSessionContext ctx) {
        try {
            String uriStr = "wss://generativelanguage.googleapis.com/ws/google.ai.generativelanguage.v1alpha.GenerativeService.BidiGenerateContent?key=" + geminiApiKey;

            geminiHttpClient.newWebSocketBuilder()
                    .buildAsync(URI.create(uriStr), new WebSocket.Listener() {
                        @Override
                        public void onOpen(WebSocket webSocket) {
                            log.info("Connected to Gemini Live API for session: {}", ctx.webSocketSession.getId());
                            ctx.geminiLiveSocket = webSocket;
                            sendGeminiLiveSetup(webSocket, ctx);
                            webSocket.request(1);
                        }

                        @Override
                        public CompletionStage<?> onText(WebSocket webSocket, CharSequence data, boolean last) {
                            String completePayload = null;
                            synchronized (ctx.geminiFrameBuffer) {
                                ctx.geminiFrameBuffer.append(data);
                                if (last) {
                                    completePayload = ctx.geminiFrameBuffer.toString();
                                    ctx.geminiFrameBuffer.setLength(0);
                                }
                            }
                            if (completePayload != null) {
                                handleGeminiLiveResponse(ctx, completePayload);
                            }
                            webSocket.request(1);
                            return null;
                        }

                        @Override
                        public CompletionStage<?> onClose(WebSocket webSocket, int statusCode, String reason) {
                            log.info("Gemini Live connection closed: status={}, reason={}", statusCode, reason);
                            ctx.geminiLiveSocket = null;
                            return null;
                        }

                        @Override
                        public void onError(WebSocket webSocket, Throwable error) {
                            log.warn("Gemini Live WebSocket error for session {}: {}",
                                    ctx.webSocketSession.getId(), error.getMessage());
                            ctx.geminiLiveSocket = null;
                            sendError(ctx.webSocketSession, "GEMINI_CONNECTION_ERROR",
                                    "Live voice service encountered a connection issue. Using fallback mode.");
                        }
                    });

        } catch (Exception e) {
            log.warn("Could not establish Gemini Live connection: {}. Using fallback engine.", e.getMessage());
        }
    }

    void sendGeminiLiveSetup(WebSocket liveSocket, ClientSessionContext ctx) {
        try {
            ObjectNode setup = buildGeminiLiveSetupPayload(ctx);
            liveSocket.sendText(setup.toString(), true);
            log.info("Sent setup message with {} tool declarations to Gemini Live for model {}",
                    geminiLiveToolRegistry.buildToolsArray().path(0).path("functionDeclarations").size(),
                    geminiLiveModel);
        } catch (Exception e) {
            log.error("Failed to send setup to Gemini Live: {}", e.getMessage());
        }
    }

    ObjectNode buildGeminiLiveSetupPayload(ClientSessionContext ctx) {
        ObjectNode setup = objectMapper.createObjectNode();
        ObjectNode setupObj = setup.putObject("setup");
        setupObj.put("model", "models/" + geminiLiveModel);

        // Modalities: AUDIO
        ObjectNode genConfig = setupObj.putObject("generationConfig");
        genConfig.putArray("responseModalities").add("AUDIO");

        // System instruction with strict grounding & confirmation workflow
        ObjectNode sysInst = setupObj.putObject("systemInstruction");
        ArrayNode parts = sysInst.putArray("parts");
        String vocabList = (ctx.vocabulary != null && !ctx.vocabulary.isEmpty())
                ? String.join(", ", ctx.vocabulary)
                : "kg, gram, packet, litre, Cash, UPI, Khata";
        parts.addObject().put("text",
                "You are DukaanSaathi, a voice assistant for Indian local Kirana shopkeepers. "
                        + "Always respond concisely in the exact language spoken or requested by the shopkeeper (Telugu, Hindi, English, Tamil, Kannada, etc.). "
                        + "STRICT GROUNDING RULES: "
                        + "1. Never invent product prices, available stock quantities, customer balances, or sales totals. Always call the provided shop tools to query the database. "
                        + "2. For creating a sale, ALWAYS call calculateSale first to validate stock and compute authoritative prices from the database. "
                        + "3. Never call finalizeSale unless the shopkeeper has explicitly confirmed the pending sale draft and you have the draftId returned by calculateSale. "
                        + "4. If a tool returns an error (such as PRODUCT_NOT_FOUND, CUSTOMER_NOT_FOUND, INSUFFICIENT_STOCK, or ALREADY_FINALIZED), clearly inform the shopkeeper without fabricating success. "
                        + "Merchant shop vocabulary: " + vocabList + ".");

        // Register Gemini Live function declarations
        setupObj.set("tools", geminiLiveToolRegistry.buildToolsArray());
        return setup;
    }

    void handleGeminiLiveResponse(ClientSessionContext ctx, String responseJson) {
        if (responseJson == null || responseJson.trim().isEmpty()) {
            return;
        }

        try {
            JsonNode root = objectMapper.readTree(responseJson);

            if (root.has("setupComplete")) {
                log.debug("Gemini Live setup completed for session {}", ctx.webSocketSession.getId());
            }

            JsonNode serverContent = root.path("serverContent");
            if (!serverContent.isMissingNode() && !serverContent.isNull()) {
                handleServerContent(ctx, serverContent);
            }

            // Check for Tool Calls from Gemini Live
            JsonNode toolCall = root.path("toolCall");
            if (!toolCall.isMissingNode() && !toolCall.isNull()) {
                handleGeminiToolCall(ctx, toolCall);
            }

        } catch (Exception e) {
            log.error("Error handling Gemini Live response for session {}: {}",
                    ctx.webSocketSession.getId(), e.getMessage());
        }
    }

    private void handleServerContent(ClientSessionContext ctx, JsonNode serverContent) {
        if (serverContent.path("interrupted").asBoolean(false)) {
            if (!ctx.awaitingConfirmation) {
                sendState(ctx.webSocketSession, "LISTENING");
            }
            return;
        }

        JsonNode inputTranscription = serverContent.path("inputTranscription");
        if (!inputTranscription.isMissingNode()) {
            String spokenText = inputTranscription.path("text").asText("").trim();
            if (!spokenText.isEmpty()) {
                ctx.lastTranscript = spokenText;
                ObjectNode transNode = objectMapper.createObjectNode();
                transNode.put("type", "transcript");
                transNode.put("text", spokenText);
                transNode.put("isFinal", true);
                sendMessage(ctx.webSocketSession, transNode);
            }
        }

        JsonNode outputTranscription = serverContent.path("outputTranscription");
        if (!outputTranscription.isMissingNode()) {
            String replyText = outputTranscription.path("text").asText("").trim();
            if (!replyText.isEmpty() && !ctx.awaitingConfirmation) {
                ObjectNode replyNode = objectMapper.createObjectNode();
                replyNode.put("type", "reply");
                replyNode.put("spokenReply", replyText);
                sendMessage(ctx.webSocketSession, replyNode);
            }
        }

        JsonNode modelTurn = serverContent.path("modelTurn");
        if (!modelTurn.isMissingNode()) {
            JsonNode parts = modelTurn.path("parts");
            if (parts.isArray()) {
                for (JsonNode p : parts) {
                    JsonNode inlineData = p.path("inlineData");
                    if (!inlineData.isMissingNode()
                            && inlineData.path("mimeType").asText("").startsWith("audio/pcm")) {
                        String audioBase64 = inlineData.path("data").asText("");
                        if (!audioBase64.isEmpty()) {
                            ObjectNode audioOut = objectMapper.createObjectNode();
                            audioOut.put("type", "audio_out");
                            audioOut.put("data", audioBase64);
                            sendMessage(ctx.webSocketSession, audioOut);
                        }
                    } else if (p.has("text") && !ctx.awaitingConfirmation) {
                        String textPart = p.path("text").asText("").trim();
                        if (!textPart.isEmpty()) {
                            ObjectNode replyNode = objectMapper.createObjectNode();
                            replyNode.put("type", "reply");
                            replyNode.put("spokenReply", textPart);
                            sendMessage(ctx.webSocketSession, replyNode);
                        }
                    }
                }
            }
        }
    }

    void handleGeminiToolCall(ClientSessionContext ctx, JsonNode toolCallNode) {
        CompletableFuture.runAsync(() -> executeToolCallsAsync(ctx, toolCallNode), toolExecutor);
    }

    private void executeToolCallsAsync(ClientSessionContext ctx, JsonNode toolCallNode) {
        try {
            DispatchResult dispatchResult = geminiToolDispatcher.dispatchToolCalls(
                    ctx.shopId,
                    ctx.userId,
                    toolCallNode,
                    ctx.lastTranscript
            );

            for (ObjectNode event : dispatchResult.getFrontendEvents()) {
                String eventType = event.path("type").asText("");
                if ("confirmation_card".equals(eventType)) {
                    ctx.awaitingConfirmation = true;
                    JsonNode draftIdNode = event.path("data").path("draftId");
                    if (!draftIdNode.isMissingNode() && !draftIdNode.isNull()) {
                        ctx.activeDraftId = draftIdNode.asText();
                    }
                } else if ("sale_finalized".equals(eventType)) {
                    ctx.awaitingConfirmation = false;
                    ctx.activeDraftId = null;
                }
                sendMessage(ctx.webSocketSession, event);
            }

            WebSocket liveSocket = ctx.geminiLiveSocket;
            if (liveSocket != null && dispatchResult.getGeminiToolResponse() != null) {
                liveSocket.sendText(dispatchResult.getGeminiToolResponse().toString(), true);
            }
        } catch (Exception e) {
            log.error("Failed during async Gemini tool dispatch for session {}: {}",
                    ctx.webSocketSession != null ? ctx.webSocketSession.getId() : "unknown", e.getMessage(), e);
            sendError(ctx.webSocketSession, "TOOL_DISPATCH_ERROR", "Unable to process voice tool request.");
        }
    }

    private void sendState(WebSocketSession session, String state) {
        try {
            ObjectNode node = objectMapper.createObjectNode();
            node.put("type", "state");
            node.put("state", state);
            sendMessage(session, node);
        } catch (Exception ignored) {
        }
    }

    private void sendError(WebSocketSession session, String errorCode, String message) {
        sendState(session, "ERROR");
        ObjectNode errMsg = objectMapper.createObjectNode();
        errMsg.put("type", "error");
        errMsg.put("errorCode", errorCode != null ? errorCode : "VOICE_ERROR");
        errMsg.put("message", message != null ? message : "An unexpected voice error occurred.");
        sendMessage(session, errMsg);
    }

    private synchronized void sendMessage(WebSocketSession session, JsonNode payload) {
        if (session != null && session.isOpen()) {
            try {
                session.sendMessage(new TextMessage(payload.toString()));
            } catch (IOException e) {
                log.error("Failed to send WebSocket message: {}", e.getMessage());
            }
        }
    }

    private boolean isSaleIntent(String lower) {
        return lower.contains("ammanu") || lower.contains("becha") || lower.contains("diya") ||
                lower.contains("sold") || lower.contains("sell") || lower.contains("kilo") ||
                lower.contains("kg") || lower.contains("packet") || lower.contains("ammestanu") ||
                lower.contains("రూపాయలు") || lower.contains("అమ్మాను") || lower.contains("दिया");
    }

    private String extractTokenFromQuery(String query) {
        if (query == null) return null;
        for (String param : query.split("&")) {
            String[] pair = param.split("=");
            if (pair.length == 2 && "token".equalsIgnoreCase(pair[0])) {
                return pair[1];
            }
        }
        return null;
    }

    @Override
    public void afterConnectionClosed(WebSocketSession session, CloseStatus status) throws Exception {
        ClientSessionContext ctx = activeSessions.remove(session.getId());
        if (ctx != null && ctx.geminiLiveSocket != null) {
            try {
                ctx.geminiLiveSocket.sendClose(WebSocket.NORMAL_CLOSURE, "Client session closed");
            } catch (Exception ignored) {
            }
            ctx.geminiLiveSocket = null;
        }
        log.info("Voice session closed for session: {}, status: {}", session.getId(), status);
    }
}
