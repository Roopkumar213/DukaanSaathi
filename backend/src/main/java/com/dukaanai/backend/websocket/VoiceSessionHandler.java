package com.dukaanai.backend.websocket;

import com.dukaanai.backend.dto.AiDtos.AiQueryResponse;
import com.dukaanai.backend.security.JwtTokenProvider;
import com.dukaanai.backend.service.AiQueryService;
import com.dukaanai.backend.service.impl.SarvamAIService;
import com.dukaanai.backend.service.impl.SarvamRealtime;
import com.dukaanai.backend.service.VoiceBusinessTools;
import com.dukaanai.backend.service.VoiceBusinessTools.ToolExecutionResult;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ArrayNode;
import com.fasterxml.jackson.databind.node.ObjectNode;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;
import org.springframework.web.socket.*;
import org.springframework.web.socket.handler.TextWebSocketHandler;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.net.URI;
import java.util.*;
import java.util.concurrent.ConcurrentHashMap;

@Component
@RequiredArgsConstructor
@Slf4j
public class VoiceSessionHandler extends TextWebSocketHandler {

    private final JwtTokenProvider jwtTokenProvider;
    private final VoiceBusinessTools voiceBusinessTools;
    private final SarvamAIService sarvam;
    private final AiQueryService aiQueryService;
    private final SarvamToolRegistry sarvamToolRegistry;
    private final SarvamToolDispatcher sarvamToolDispatcher;
    private final ObjectMapper objectMapper;

    @Value("${dukaanai.ai.provider:sarvam}")
    private String provider = "sarvam";

    private final Map<String, ClientSessionContext> activeSessions = new ConcurrentHashMap<>();
    private static final int MAX_AUDIO = 28 * 16000 * 2;

    private static class ClientSessionContext {
        String shopId;
        String userId;
        WebSocketSession webSocketSession;
        volatile String activeDraftId;
        String language = "en";
        volatile SarvamRealtime stream;
        void resetAudio() {
            var current = stream;
            stream = null;
            if (current != null) current.close();
            pcm.reset();
        }
        final ByteArrayOutputStream pcm = new ByteArrayOutputStream();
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
            session.close(new CloseStatus(4001, "Shop required"));
            return;
        }

        ClientSessionContext context = new ClientSessionContext();
        context.shopId = shopId;
        context.userId = userId;
        context.webSocketSession = session;

        // Fetch dynamic vocabulary from database
        List<String> vocabulary = voiceBusinessTools.getShopContextVocabulary(shopId);
        activeSessions.put(session.getId(), context);

        log.info("Voice session established for merchant: {} (shop: {}, session: {})", merchantName, shopId, session.getId());

        // Notify client that session is ready
        ObjectNode readyMsg = objectMapper.createObjectNode();
        readyMsg.put("type", "session_ready");
        readyMsg.put("shopId", shopId);
        readyMsg.put("merchantName", merchantName);
        readyMsg.put("model", sarvam.model());
        readyMsg.put("provider", provider);
        ArrayNode vocabArr = readyMsg.putArray("vocabulary");
        vocabulary.forEach(vocabArr::add);

        sendMessage(session, readyMsg);
    }

    @Override
    protected void handleTextMessage(WebSocketSession session, TextMessage message) {
        var ctx = activeSessions.get(session.getId());
        if (ctx == null) return;
        try {
            JsonNode node = objectMapper.readTree(message.getPayload());
            String type = node.path("type").asText();
            if ("interrupt".equals(type)) {
                ctx.resetAudio();
                return;
            }
            if ("confirm_sale".equals(type) || "cancel_sale".equals(type)) {
                String id = node.path("draftId").asText();
                if (!id.equals(ctx.activeDraftId)) {
                    sendError(session, "INVALID_DRAFT", "Review the current sale before confirming.");
                    return;
                }
                if ("confirm_sale".equals(type)) handleSaleConfirmation(ctx, id, node.path("paymentMode").asText(""));
                else handleSaleCancellation(ctx, id);
                return;
            }
            if (ctx.activeDraftId != null) {
                sendState(session, "CONFIRMATION_REQUIRED");
                return;
            }
            if ("audio".equals(type)) {
                byte[] chunk = Base64.getDecoder().decode(node.path("data").asText());
                if (chunk.length % 2 != 0 || ctx.pcm.size() + chunk.length > MAX_AUDIO) {
                    ctx.resetAudio();
                    sendError(session, "AUDIO_LIMIT", "Please speak for less than 28 seconds.");
                    return;
                }
                // Older clients omit the turn number and still use the REST path.
                if (ctx.pcm.size() == 0 && chunk.length > 0 && node.has("turn") && enabled()) {
                    long turn = node.path("turn").asLong();
                    ctx.language = node.path("language").asText("en");
                    ctx.stream = sarvam.stream(ctx.language, partial ->
                            sendMessage(session, objectMapper.createObjectNode()
                                    .put("type", "transcript_partial").put("turn", turn).put("text", partial)));
                }
                ctx.pcm.writeBytes(chunk);
                var current = ctx.stream;
                if (current != null) current.audio(chunk);
                return;
            }
            boolean voice = "audio_end".equals(type);
            if (!voice && !"text_query".equals(type)) return;
            ctx.language = node.path("language").asText("en");
            sendState(session, "PROCESSING");
            byte[] audio = ctx.pcm.toByteArray();
            if (!voice) ctx.resetAudio();
            String text = node.path("text").asText();
            if (voice) {
                if (!enabled()) {
                    ctx.resetAudio();
                    sendError(session, "VOICE_UNAVAILABLE", "Configure Sarvam on the server to use the microphone.");
                    return;
                }
                var current = ctx.stream;
                String live = current == null || audio.length < 3200 ? null : current.finish();
                ctx.resetAudio();
                if (!session.isOpen()) return;
                if (live != null) text = live;
                else text = audio.length < 3200 ? "" : sarvam.transcribe(audio, ctx.language);
            }
            if (text.isBlank()) {
                sendError(session, "NO_SPEECH", "No speech detected. Please try again.");
                return;
            }
            sendMessage(session, objectMapper.createObjectNode().put("type", "transcript").put("text", text));
            process(ctx, text, voice);
        } catch (Exception ex) {
            ctx.resetAudio();
            log.warn("Assistant request failed: {}", ex.getClass().getSimpleName());
            sendError(session, "ASSISTANT_ERROR", "Unable to process this request. Check your records before retrying.");
        }
    }

    private boolean enabled() {
        return "sarvam".equalsIgnoreCase(provider) && sarvam.configured();
    }

    private void process(ClientSessionContext ctx, String text, boolean voice) throws IOException {
        if (enabled()) {
            String command = sarvam.normalizeCommand(text);
            JsonNode calls = sarvam.selectTool(command, sarvamToolRegistry.buildToolsArray());
            // A direct sale can be transcribed correctly even when the model omits its tool call.
            if (calls.isEmpty() && command.matches("(?i)^\\s*(?:I +)?sold +.+ +to +.+")) {
                var sale = sarvam.parseNaturalSale(command);
                var args = objectMapper.createObjectNode().put("customerName", sale.getCustomerName());
                var items = args.putArray("items");
                for (var item : sale.getItems()) {
                    items.addObject().put("productName", item.getName())
                            .put("quantity", item.getQuantity()).put("unit", item.getUnit());
                }
                if (sale.getPaymentMode() != null) args.put("paymentMode", sale.getPaymentMode());
                if (sale.getAmountPaid() != null) args.put("claimedAmount", sale.getAmountPaid());
                var fallback = objectMapper.createArrayNode();
                fallback.addObject().put("id", "sale-review").putObject("function")
                        .put("name", SarvamToolRegistry.FN_CALCULATE_SALE).put("arguments", args.toString());
                calls = fallback;
            }
            // A sale already validates stock and customer details. Ignore redundant lookups
            // accompanying one draft, but never choose between multiple distinct sales.
            List<JsonNode> drafts = new ArrayList<>();
            for (JsonNode call : calls) {
                if (SarvamToolRegistry.FN_CALCULATE_SALE.equals(call.at("/function/name").asText())) {
                    drafts.add(call);
                }
            }
            if (calls.size() > 1 && drafts.size() != 1) {
                sendError(ctx.webSocketSession, "MULTIPLE_REQUESTS", "Please ask for one shop operation at a time.");
                return;
            }
            if (calls.size() > 0) {
                JsonNode selected = drafts.isEmpty() ? calls.get(0) : drafts.getFirst();
                JsonNode fn = selected.path("function");
                ObjectNode turn = objectMapper.createObjectNode();
                turn.putArray("functionCalls").addObject().put("id", selected.path("id").asText())
                        .put("name", fn.path("name").asText())
                        .set("args", objectMapper.readTree(fn.path("arguments").asText()));
                var result = sarvamToolDispatcher.dispatchToolCalls(ctx.shopId, ctx.userId, turn, text);
                for (ObjectNode event : result.getFrontendEvents()) {
                    if ("confirmation_card".equals(event.path("type").asText())) {
                        ctx.activeDraftId = event.at("/data/draftId").asText();
                        sendMessage(ctx.webSocketSession, event);
                        // Confirmation must not queue behind localization or speech synthesis.
                        if (voice) speakDraft(ctx, text, event.path("spokenReply").asText());
                        return;
                    }
                    sendMessage(ctx.webSocketSession, event);
                }
                if (!result.getFrontendEvents().isEmpty()) return;
                JsonNode facts = result.getSarvamToolResponse().at("/toolResponse/functionResponses/0/response");
                String answer = facts.path("message").asText();
                if (facts.path("success").asBoolean()) {
                    String localized = sarvam.generateGroundedResponse(text, fn.path("name").asText(),
                            answer, ctx.language);
                    if (localized != null) answer = localized;
                }
                reply(ctx, answer, facts, voice);
                return;
            }
            text = command;
        }
        AiQueryResponse query = aiQueryService.executeQuery(ctx.shopId, text, ctx.language);
        if ("CREATE_SALE".equals(query.getQueryType())) {
            reply(ctx, "No sale saved. Repeat the sale with the customer, quantity, unit and payment, or use Sales.", null, voice);
            return;
        }
        reply(ctx, query.getReply(), query.getData(), voice);
    }

    private void reply(ClientSessionContext ctx, String text, Object data, boolean voice) {
        ObjectNode reply = objectMapper.createObjectNode().put("type", "reply").put("spokenReply", text);
        reply.set("data", objectMapper.valueToTree(data));
        sendMessage(ctx.webSocketSession, reply);
        if (voice) speak(ctx, text);
        else sendState(ctx.webSocketSession, "READY");
    }

    private void speakDraft(ClientSessionContext ctx, String request, String summary) {
        String id = ctx.activeDraftId;
        String language = ctx.language;
        Thread.startVirtualThread(() -> {
            try {
                String translated = SarvamAIService.locale(language).equals("en-IN") ? null
                        : sarvam.generateGroundedResponse(request, "Draft awaiting confirmation", summary, language);
                if (!id.equals(ctx.activeDraftId)) return;
                String audio = sarvam.synthesize(translated == null ? summary : translated, language);
                if (id.equals(ctx.activeDraftId) && audio != null && !audio.isBlank()) {
                    sendMessage(ctx.webSocketSession, objectMapper.createObjectNode()
                            .put("type", "audio_out").put("draftId", id).put("data", audio));
                }
            } catch (RuntimeException ex) {
                log.warn("Draft audio unavailable, keeping the review card");
            }
        });
    }

    private void speak(ClientSessionContext ctx, String text) {
        try {
            String audio = sarvam.synthesize(text, ctx.language);
            if (audio.isBlank()) throw new IllegalStateException();
            sendMessage(ctx.webSocketSession, objectMapper.createObjectNode().put("type", "audio_out").put("data", audio));
        } catch (RuntimeException ex) {
            log.warn("Sarvam audio unavailable, keeping the text reply");
            sendState(ctx.webSocketSession, ctx.activeDraftId == null ? "READY" : "CONFIRMATION_REQUIRED");
        }
    }

    private void handleSaleConfirmation(ClientSessionContext ctx, String draftId, String paymentMode) {
        sendState(ctx.webSocketSession, "PROCESSING");
        ToolExecutionResult result = voiceBusinessTools.finalizeSale(ctx.shopId, ctx.userId, draftId, paymentMode);

        if (result.isSuccess()) {
            ctx.activeDraftId = null;

            ObjectNode resp = objectMapper.createObjectNode();
            resp.put("type", "sale_finalized");
            resp.put("spokenReply", result.getMessage());
            resp.set("data", objectMapper.valueToTree(result.getData()));
            sendMessage(ctx.webSocketSession, resp);
        } else {
            if (!"CLARIFY_PAYMENT".equals(result.getErrorCode())) ctx.activeDraftId = null;
            sendError(ctx.webSocketSession, result.getErrorCode(), result.getMessage());
        }
    }

    private void handleSaleCancellation(ClientSessionContext ctx, String draftId) {
        String targetDraftId = (draftId != null && !draftId.trim().isEmpty()) ? draftId.trim() : ctx.activeDraftId;
        voiceBusinessTools.cancelSaleDraft(ctx.shopId, targetDraftId);
        ctx.activeDraftId = null;

        sendState(ctx.webSocketSession, "READY");
        ObjectNode cancelNode = objectMapper.createObjectNode();
        cancelNode.put("type", "sale_cancelled");
        cancelNode.put("message", "Sale draft cancelled.");
        sendMessage(ctx.webSocketSession, cancelNode);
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

    private void sendMessage(WebSocketSession session, JsonNode payload) {
        if (session == null) return;
        synchronized (session) {
            try {
                if (session.isOpen()) session.sendMessage(new TextMessage(payload.toString()));
            } catch (IOException e) {
                log.error("Failed to send WebSocket message: {}", e.getMessage());
            }
        }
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
    public void afterConnectionClosed(WebSocketSession session, CloseStatus status) {
        var ctx = activeSessions.remove(session.getId());
        if (ctx != null) ctx.resetAudio();
        if (ctx != null && ctx.activeDraftId != null) {
            String draftId = ctx.activeDraftId;
            ctx.activeDraftId = null;
            voiceBusinessTools.cancelSaleDraft(ctx.shopId, draftId);
        }
    }
}
