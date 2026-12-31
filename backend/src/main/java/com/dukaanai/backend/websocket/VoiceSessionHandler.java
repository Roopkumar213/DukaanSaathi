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
import java.math.BigDecimal;
import com.dukaanai.backend.service.VoiceBusinessTools.StockDraft;
import java.util.*;
import com.dukaanai.backend.service.ShopQuestions;
import com.dukaanai.backend.service.GroqConversation;
import com.dukaanai.backend.service.ShopDrafts;
import com.dukaanai.backend.service.ShopIntent;
import static com.dukaanai.backend.service.ShopQuestions.*;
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
    private final ShopQuestions questions;
    private final ShopDrafts draftsService;
    private final GroqConversation conversation;
    private final com.dukaanai.backend.service.PurchasePlanner planner;
    private final com.dukaanai.backend.service.DailyClose closing;
    private final com.dukaanai.backend.service.CorrectionNames correctionNames;
    private final com.dukaanai.backend.service.ConversationHistory history;
    private final ShopIntent intents;

    @Value("${dukaanai.ai.provider:sarvam}")
    private String provider = "sarvam";

    private final Map<String, ClientSessionContext> activeSessions = new ConcurrentHashMap<>();
    private static final int MAX_AUDIO = 28 * 16000 * 2;

    private static class ClientSessionContext {
        String shopId;
        String userId;
        String question;
        Map<String,String> subjects = Map.of();
        boolean voiceQuestion;
        WebSocketSession webSocketSession;
        volatile String activeDraftId;
        StockDraft stock;
        BigDecimal proposedPrice;
        final GroqConversation.Memory dialogue = new GroqConversation.Memory();
        final ShopIntent.Memory recent = new ShopIntent.Memory();
        final ShopQuestions.Context memory = new ShopQuestions.Context();
        ShopDrafts.Repayment repayment;
        ObjectNode saleCard;
        BigDecimal paid;
        String mode;
        boolean partial;
        String language = "en";
        String lastProduct;
        String lastSpeechKey, lastSpeech;
        volatile SarvamRealtime stream;
        SpeechFilter filter = new SpeechFilter();
        void resetAudio() {
            var current = stream;
            stream = null;
            if (current != null) current.close();
            pcm.reset();
            filter = new SpeechFilter();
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
        readyMsg.put("historySupported", true);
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
            if ("history_request".equals(type)) {
                sendHistory(ctx, node);
                return;
            }
            ctx.voiceQuestion = false;
            ctx.question = switch (type) {
                case "confirm_sale" -> "Confirm sale";
                case "cancel_sale" -> "Cancel sale";
                case "stock_decision" -> node.path("confirm").asBoolean() ? "Confirm stock update" : "Cancel stock update";
                default -> null;
            };
            if ("interrupt".equals(type)) {
                ctx.resetAudio();
                return;
            }
            if ("edit_line".equals(type)) {
                if (ctx.activeDraftId == null || !ctx.activeDraftId.equals(node.path("draftId").asText())) {
                    reply(ctx,"This bill changed. Review the latest draft.",null,false);
                    return;
                }
                int index=node.path("index").asInt(-1);
                var lines=ctx.saleCard.at("/data/items");
                String value=node.path("quantity").asText();
                if (index<0 || index>=lines.size() || !value.matches("[0-9]{1,8}(?:[.][0-9]{1,3})?")
                        || new BigDecimal(value).signum()<=0) {
                    reply(ctx,"Choose a line and enter a positive quantity.",null,false);
                    return;
                }
                var line=lines.get(index);
                ctx.question="Change "+line.path("productName").asText()+" to "+value+" "+line.path("unit").asText();
                applyCorrection(ctx,ctx.question,false,com.dukaanai.backend.service.BillCorrection.replace(lines,line,new BigDecimal(value)));
                return;
            }
            if ("edit_payment".equals(type)) {
                if (!node.path("draftId").asText().equals(ctx.activeDraftId)
                        || !"PENDING".equals(ctx.saleCard.at("/data/paymentMode").asText())) return;
                // Even a half-typed amount must invalidate the previous spoken selection.
                ctx.mode = null;
                ctx.paid = null;
                ctx.partial = false;
                String mode = node.path("mode").asText();
                if ("KHATA".equals(mode)) ctx.mode = mode;
                else if (("CASH".equals(mode) || "UPI".equals(mode)) && node.path("amount").isNumber()) {
                    var amount = node.path("amount").decimalValue();
                    var total = ctx.saleCard.at("/data/totalAmount").decimalValue();
                    if (amount.signum() > 0 && amount.scale() <= 2 && amount.compareTo(total) <= 0) {
                        ctx.mode = mode;
                        ctx.paid = amount;
                        ctx.partial = amount.compareTo(total) < 0;
                    }
                }
                return;
            }
            if ("confirm_sale".equals(type) || "cancel_sale".equals(type)) {
                String id = node.path("draftId").asText();
                if (!id.equals(ctx.activeDraftId)) {
                    sendError(session, "INVALID_DRAFT", "Review the current sale before confirming.");
                    return;
                }
                if ("confirm_sale".equals(type)) {
                    if (node.has("amount") && !node.path("amount").isNumber()) {
                        sendError(session, "CLARIFY_PAYMENT", "Enter a valid payment amount.");
                        return;
                    }
                    handleSaleConfirmation(ctx, id, node.path("paymentMode").asText(""),
                            node.has("amount") ? node.path("amount").decimalValue() : null);
                }
                else handleSaleCancellation(ctx, id);
                return;
            }
            if ("stock_decision".equals(type)) {
                if (ctx.stock != null && ctx.stock.id().equals(node.path("id").asText())) {
                    stockTurn(ctx, node.path("confirm").asBoolean() ? "confirm" : "cancel", false);
                } else reply(ctx, "Stock review expired. Check inventory before retrying.", null, false);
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
                    java.util.function.Consumer<String> listener = partial ->
                            sendMessage(session, objectMapper.createObjectNode()
                                    .put("type", "transcript_partial").put("turn", turn).put("text", partial));
                    var hints = intents.speechTerms(ctx.shopId,ctx.language);
                    ctx.stream = hints.isEmpty() ? sarvam.stream(ctx.language,listener)
                            : sarvam.stream(ctx.language,listener,hints);
                }
                // Preserve original samples for independent REST recovery; only stream the filtered copy.
                ctx.pcm.writeBytes(chunk);
                ctx.filter.process(chunk);
                var current = ctx.stream;
                if (current != null) current.audio(chunk);
                return;
            }
            boolean voice = "audio_end".equals(type);
            if (!voice && !"text_query".equals(type)) return;
            ctx.language = node.path("language").asText("en");
            sendState(session, "PROCESSING");
            try (var deadline = voice ? com.dukaanai.backend.service.impl.VoiceDeadline.start() : null) {
                byte[] audio = ctx.pcm.toByteArray();
                if (!voice) ctx.resetAudio();
                boolean local=false;
                String text = node.path("text").asText();
                if (voice) {
                    if (!enabled()) {
                        ctx.resetAudio();
                        sendError(session, "VOICE_UNAVAILABLE", "Configure Sarvam on the server to use the microphone.");
                        return;
                    }
                    var current = ctx.stream;
                    if (ctx.filter.backgroundOnly()) {
                        ctx.resetAudio();
                        sendError(session,"NO_SPEECH","Please speak closer to the microphone.");
                        return;
                    }
                    String live = current == null || audio.length < 3200 ? null : current.finish();
                    ctx.resetAudio();
                    if (!session.isOpen()) return;
                    if (live != null && !live.isBlank()) text = live;
                    else {
                        boolean failed=false;
                        text="";
                        if (audio.length>=3200) {
                            // A failed realtime connection already tried Sarvam. Keep time for answering.
                            if (current!=null && sarvam.localEnabled()) {
                                text=sarvam.localTranscript(audio,ctx.language);
                                local=text!=null && !text.isBlank();
                            }
                            if (!local) {
                                try {
                                    text=sarvam.localEnabled() ? sarvam.transcribe(audio,ctx.language) : recognize(audio,ctx.language);
                                } catch (org.springframework.web.client.RestClientException unavailable) {
                                    failed=true;
                                    text="";
                                }
                            }
                            if (current==null && (text==null || text.isBlank())) {
                                text=sarvam.localTranscript(audio,ctx.language);
                                local=text!=null && !text.isBlank();
                            }
                        }
                        if (text==null || text.isBlank()) {
                            if (failed) {
                                sendError(session,"VOICE_TIMEOUT","I couldn't recognize that request. Please repeat or type it.");
                                return;
                            }
                            text="";
                        }
                    }
                }
                if (voice && !local && text!=null && intents.needsSecondListen(ctx.shopId,text)) {
                    // Ask for a second transcription only on uncertain audio. Do not replace an amount by guessing.
                    try {
                        String second=sarvam.transcribe(audio,ctx.language);
                        if (!second.isBlank() && intents.consistentRetry(text,second)) text=second;
                    } catch (org.springframework.web.client.RestClientException ignored) {
                        // The evidence checks below still apply to the original transcript.
                    }
                }
                if (text.isBlank()) {
                    sendError(session, "NO_SPEECH", "No speech detected. Please try again.");
                    return;
                }
                if (voice && normalize(text).matches("kilo|kg|kilogram|litre|liter|l|grams?|g|uh|um")) {
                    sendError(session,"NO_SPEECH","I heard only a fragment. Please repeat the full question.");
                    return;
                }
                sendMessage(session, objectMapper.createObjectNode().put("type", "transcript").put("text", text)
                        .put("recognizer",local?"local":"sarvam"));
                ctx.question = text;
                ctx.voiceQuestion = voice;
                if (local) {
                    // Never route an unverified transcript or persist it as a completed question.
                    ctx.question=null;
                    String help=switch(SarvamAIService.locale(ctx.language)) {
                        case "te-IN" -> "విన్న మాటలు సరిచూసి పంపండి. ఇంకా ఏదీ నమోదు కాలేదు.";
                        case "hi-IN" -> "बोले हुए शब्द जाँचकर भेजें। अभी कुछ दर्ज नहीं हुआ है।";
                        default -> "Check the words, names and amounts before sending. Nothing was saved.";
                    };
                    sendMessage(session,objectMapper.createObjectNode().put("type","reply")
                            .put("reviewSpeech",true).put("spokenReply",help));
                    sendState(session,"READY");
                    return;
                }
                process(ctx, text, voice);
            }
        } catch (Exception ex) {
            ctx.resetAudio();
            if (ctx.activeDraftId != null) {
                sendError(session, "CLARIFY_PAYMENT", "Could not process this step. Check Sales before retrying.");
                return;
            }
            log.warn("Assistant request failed: {}", ex.getClass().getSimpleName());
            sendError(session, "ASSISTANT_ERROR", "Unable to process this request. Check your records before retrying.");
        }
    }

    // Retry recognition only. Never retry routing or any business operation.
    private String recognize(byte[] audio,String language) {
        try {
            return sarvam.transcribe(audio,language);
        } catch (org.springframework.web.client.ResourceAccessException timeout) {
            return sarvam.transcribe(audio,language);
        } catch (org.springframework.web.client.RestClientResponseException response) {
            if (!response.getStatusCode().is5xxServerError()) throw response;
            return sarvam.transcribe(audio,language);
        }
    }

    private boolean enabled() {
        return "sarvam".equalsIgnoreCase(provider) && sarvam.configured();
    }

    private String pendingSummary(ClientSessionContext ctx) {
        var draft = objectMapper.createObjectNode();
        if (ctx.activeDraftId != null && ctx.saleCard != null) {
            var data = ctx.saleCard.path("data");
            draft.put("kind","sale").put("customer", data.path("customerName").asText());
            var lines = draft.putArray("items");
            for (var line : data.path("items")) {
                lines.addObject().put("name",line.path("productName").asText())
                        .put("unit",line.path("unit").asText()).set("qty",line.path("quantity"));
            }
        } else if (ctx.stock != null) {
            draft.put("kind","stock").put("name",ctx.stock.name()).put("qty",ctx.stock.quantity())
                    .put("unit",ctx.stock.unit());
        } else if (ctx.repayment != null) {
            draft.put("kind","repayment").put("customer",ctx.repayment.name()).put("amount",ctx.repayment.amount());
        } else return "none";
        return draft.toString();
    }

    private boolean routeIntent(ClientSessionContext ctx, String text, boolean voice) {
        String raw=normalize(text);
        ctx.subjects = Map.of();
        boolean clear = raw.matches("clear (?:memory|conversation)|forget our conversation|start over");
        if (clear || ctx.recent.expire()) {
            ctx.recent.clear();
            ctx.lastSpeechKey=null; ctx.lastSpeech=null;
            ctx.dialogue.clear();
            ctx.memory.customerId=null;
            ctx.memory.product=null;
            ctx.memory.inventory=null;
            ctx.lastProduct=null;
            ctx.memory.page=null;
        }
        if (clear) {
            ctx.question=null;
            reply(ctx,"Conversation cleared.",null,voice);
            return true;
        }
        boolean bill=ctx.activeDraftId!=null;
        String pending = pendingSummary(ctx);
        boolean busy=!"none".equals(pending);
        // Resolve edits against the open card before asking a model about an unrelated question.
        if (bill) {
            String choice = paymentChoice(raw);
            if (choice != null) {
                paymentTurn(ctx,choice,voice);
                return true;
            }
            if (raw.matches("^(?:please )?(?:change|correct|update|make) .+ to [0-9]+(?:[.][0-9]+)?(?: [a-z]+)?$")) {
                correctQuantity(ctx,raw,voice);
                return true;
            }
        }
        if (ctx.repayment!=null && raw.matches("cash|upi|confirm repayment|confirm payment|cancel|cancel repayment")) {
            repaymentTurn(ctx,raw,voice);
            return true;
        }
        if (ctx.stock!=null && raw.matches("(?:please )?(?:keep|leave) (?:it |the )?(?:at [₹0-9].*|(?:current |existing |same )?(?:selling )?price(?: unchanged)?)|[0-9]+(?:[.][0-9]+)?|selling price")) {
            stockTurn(ctx,raw,voice);
            return true;
        }
        if (!busy && ctx.lastProduct!=null && raw.matches("1 (?:kg|l) price")) {
            var item=objectMapper.createObjectNode().put("name",ctx.lastProduct).put("qty",1).put("unit",raw.split(" ")[1]);
            var quote=objectMapper.createObjectNode().put("op","quote");
            quote.putArray("items").add(item);
            try { reply(ctx,intents.render(intents.read(ctx.shopId,quote),ctx.language),null,voice); }
            catch (IllegalArgumentException invalid) { reply(ctx,invalid.getMessage(),null,voice); }
            return true;
        }
        if (!busy && questions.requiresRecords(raw)) {
            ctx.memory.product=ctx.lastProduct;
            String answer=questions.answer(ctx.shopId,raw,ctx.memory);
            if (answer!=null) {
                ctx.lastProduct=ctx.memory.product;
                reply(ctx,answer,ctx.memory.page==null?null:Map.of("kind","navigate","page",ctx.memory.page),voice);
                return true;
            }
        }
        if (!busy && !has(raw,"do not|don't|never|didn't|not|without|hypothetical|if|suppose|how|what|show|list|why|whether|would")) {
            try {
                if (has(raw,"repayment|paid|repaid|payment from") && !has(raw,"sale|sold|bill|sell")
                        && has(raw,"repayment|khata|payment from|towards|rupees?|repaid")) {
                    var review=draftsService.repayment(ctx.shopId,raw,ctx.memory.customerId);
                    if (review!=null) {
                        ctx.repayment=review;
                        reply(ctx,review.review(),Map.of("kind","repayment","ready",review.method()!=null),voice);
                        return true;
                    }
                }
            } catch(IllegalArgumentException invalid) {
                reply(ctx,invalid.getMessage(),null,voice);
                return true;
            }
        }
        // Explicit transaction decisions stay on the original validated path.
        if (busy && raw.matches("(?:confirm|cancel)(?: sale| repayment| stock| payment)?|cash|upi|khata|paid fully|fully paid|partial|selling price|keep current price"))
            return false;
        String request=voice ? ShopIntent.spokenUnits(text) : text;
        var plan=intents.plan(ctx.shopId,request,ctx.language,ctx.recent.snapshot(),pending);
        if(plan==null || !plan.isObject()) return false;
        String op=plan.path("op").asText();
        if ("unavailable".equals(op)) {
            reply(ctx, "I couldn't check that request. Nothing was saved. Please try again.", null, voice);
            return true;
        }
        try {
            if (op.equals("report") && plan.path("daysAgo").canConvertToInt() && plan.path("daysAgo").isIntegralNumber() && plan.path("daysAgo").longValue()==0) {
                report(ctx,voice);
                return true;
            }
            String answer=intents.read(ctx.shopId,plan);
            if(answer!=null){
                ctx.subjects = ShopIntent.Memory.readSubjects(plan);
                if (ctx.subjects.containsKey("product")) {
                    ctx.lastProduct=ctx.subjects.get("product");
                    ctx.memory.product=ctx.lastProduct;
                }
                reply(ctx,intents.render(answer,ctx.language),null,voice);
                return true;
            }
            if(op.equals("advice") || op.equals("clarify")){
                String response=plan.path("answer").asText("").trim();
                if(response.isEmpty())return false;
                reply(ctx,response,null,voice);
                return true;
            }
            if (busy) {
                if (op.equals("cancel")) {
                    if (bill) handleSaleCancellation(ctx,ctx.activeDraftId);
                    else if(ctx.stock!=null) stockTurn(ctx,"cancel",voice);
                    else repaymentTurn(ctx,"cancel",voice);
                    return true;
                }
                if (bill && op.equals("correct")) {
                    var item=ShopIntent.one(plan);
                    JsonNode lines=ctx.saleCard.at("/data/items");
                    var name=item.path("name").asText("");
                    for(var line:lines){
                        if(line.path("productName").asText().equalsIgnoreCase(name) || (lines.size()==1 && name.isBlank())){
                            var qty=ShopIntent.quantity(item,line.path("unit").asText());
                            applyCorrection(ctx,text,voice,com.dukaanai.backend.service.BillCorrection.replace(lines,line,qty));
                            return true;
                        }
                    }
                    throw new IllegalArgumentException("Which item on this bill should I change?");
                }
                return false;
            }
            switch(op){
                case "sale" -> {
                    var items=plan.path("items");
                    if(!items.isArray()||items.isEmpty())throw new IllegalArgumentException("Which items and quantities should I bill?");
                    var lines=new ArrayList<Map<String,Object>>();
                    for(var i:items){
                        var product=intents.product(ctx.shopId,i);
                        var qty=ShopIntent.quantity(i,product.getUnit());
                        if(lines.stream().anyMatch(l->product.getName().equals(l.get("name"))))
                            throw new IllegalArgumentException("Please give one total quantity per product.");
                        lines.add(Map.of("name",product.getName(),"quantity",qty,"unit",product.getUnit()));
                    }
                    var customer=plan.path("customer").asText("").trim();
                    if(customer.isEmpty())customer="Walk-in";
                    var result=voiceBusinessTools.calculateSale(ctx.shopId,customer,lines,"PENDING",null,text);
                    if(!result.isSuccess()) reply(ctx,result.getMessage(),null,voice);
                    else {
                        var data=objectMapper.valueToTree(result.getData());
                        String message="Bill for "+customer+" is ₹"+fmt(data.path("totalAmount").decimalValue())+". Paid fully, partially, or on Khata?";
                        var total=data.path("totalAmount").decimalValue();
                        var tender=draftTender(raw,total);
                        if (tender!=null) {
                            ((ObjectNode)data).put("selectedMode",tender.mode()).put("selectedAmount",tender.amount());
                            message="Bill for "+customer+" is ₹"+fmt(total)+". "+tender.mode()+" ₹"+fmt(tender.amount())
                                    +", ₹"+fmt(total.subtract(tender.amount()))+" due. Review before confirming.";
                        }
                        if ("te-IN".equals(SarvamAIService.locale(ctx.language))) {
                            message="బిల్లు మొత్తం ₹"+fmt(total)+". "+
                                    (tender==null ? "పూర్తిగా చెల్లించారా, కొంత చెల్లించారా లేదా ఖాతాలో వేయాలా?"
                                            : paymentSummary(ctx.language,tender.mode(),tender.amount(),total));
                        }
                        var card=objectMapper.createObjectNode().put("type","confirmation_card").put("spokenReply",message);
                        card.set("data",data);
                        ctx.saleCard=card;
                        ctx.activeDraftId=data.path("draftId").asText();
                        ctx.paid=tender==null?null:tender.amount();
                        ctx.mode=tender==null?null:tender.mode();
                        ctx.partial=false;
                        sendAnswer(ctx,card);
                        if(voice)speakDraft(ctx,text,message);
                    }
                }
                case "restock" -> {
                    var item=ShopIntent.one(plan);
                    var stock=intents.stockItem(ctx.shopId,plan,request);
                    JsonNode rate=plan.hasNonNull("price")?plan.get("price"):item.get("price");
                    BigDecimal price=rate!=null && !rate.isNull()?ShopIntent.number(rate):null;
                    if(price!=null && (price.signum()==0 || price.scale()>2))throw new IllegalArgumentException("Please check the price.");
                    ctx.stock=voiceBusinessTools.prepareStock(ctx.shopId,stock.name(),stock.unit(),stock.quantity(),null);
                    ctx.proposedPrice=price;
                    if (ctx.stock.previousPrice()!=null && has(raw,"unchanged|keep (?:the )?(?:current|existing|same) (?:selling )?price"))
                        setPrice(ctx,ctx.stock.previousPrice());
                    else if (price!=null && (plan.path("selling").asBoolean() && has(raw,"selling|sell|retail|అమ్మకపు|बिक्री")
                            || (ctx.stock.previousPrice()!=null && price.compareTo(ctx.stock.previousPrice())==0))) setPrice(ctx,price);
                    showStock(ctx,voice);
                }
                case "repay" -> {
                    ctx.repayment=intents.repayment(ctx.shopId,plan);
                    reply(ctx,ctx.repayment.review(),Map.of("kind","repayment","ready",ctx.repayment.method()!=null),voice);
                }
                default -> {return false;}
            }
            return true;
        } catch(IllegalArgumentException invalid) {
            reply(ctx,invalid.getMessage(),null,voice);
            return true;
        }
    }

    private void process(ClientSessionContext ctx, String text, boolean voice) throws IOException {
        if (enabled()) {
            if (routeIntent(ctx,text,voice)) return;
            String command = sarvam.normalizeCommand(text);
            if (command != null && normalize(command).matches("confirm(?: sale| stock| payment| repayment)?")
                    && !normalize(text).equals(normalize(command))) {
                reply(ctx,"Please confirm explicitly using the review controls or type the confirmation.",null,voice);
                return;
            }
            if (command==null || command.isBlank()) {
                reply(ctx,"Please repeat that with the product or customer name.",null,voice);
                return;
            }
            String answerText = normalize(command);
            // Context is valid for the immediately following turn only. Keep the transcript intact.
            var previousView = ctx.memory.inventory;
            ctx.memory.inventory = null;
            if (ctx.repayment != null) {
                repaymentTurn(ctx,answerText,voice);
                return;
            }
            if (ctx.activeDraftId != null) {
                if (answerText.matches("^(?:please )?(?:change|correct|make|update|actually|i said|i meant|no(?=[, ]+(?:bro|i |[0-9]|one|two|three|four|five|six|seven|eight|nine|ten)))\\b.*")) {
                    correctQuantity(ctx, answerText, voice);
                    return;
                }
                paymentTurn(ctx, answerText, voice);
                return;
            }
            if (ctx.stock != null) {
                stockTurn(ctx, answerText, voice);
                return;
            }
            if (answerText.matches("(?:hi|hey|hello|good morning|good evening|thanks|thank you|namaste|how are you|what can you do)(?: (?:bro|saathi|there|today))?")) {
                String greeting=answerText.startsWith("thank") ? "You're welcome! What else can I help with?"
                        : "Hello! I can check stock, review Khata, draft a bill or look up sales. What would you like to do?";
                if (SarvamAIService.locale(ctx.language).equals("te-IN"))
                    greeting="\u0c28\u0c2e\u0c38\u0c4d\u0c15\u0c3e\u0c30\u0c02! \u0c2e\u0c40\u0c15\u0c41 \u0c0f \u0c38\u0c39\u0c3e\u0c2f\u0c02 \u0c15\u0c3e\u0c35\u0c3e\u0c32\u0c3f?";
                reply(ctx,greeting,null,voice);
                return;
            }
            if (answerText.matches("clear (?:memory|conversation)|forget our conversation|start over")) {
                ctx.dialogue.clear();
                ctx.memory.customerId=null;
                ctx.lastProduct=null;
                reply(ctx,"Conversation cleared.",null,voice);
                return;
            }
            if (answerText.matches(".*\\b(?:do not|don't|never) (?:check|look up|fetch|read|show)\\b.*")) {
                var adviceOnly=java.util.regex.Pattern.compile("\\b(?:explain|why|how should|give me advice)\\b.*").matcher(command.toLowerCase(Locale.ROOT));
                String response=adviceOnly.find()?conversation.advice(ctx.dialogue,adviceOnly.group(),ctx.language,sarvam)
                        :"I won't look up records. What would you like to discuss?";
                reply(ctx,response,null,voice);
                return;
            }
            if (decision(ctx, answerText, voice)) return;
            boolean followUp = ctx.dialogue.active() && answerText.matches(
                    "(?:why(?: .*)?|how so|what else|what next|then what|tell me more|go on|continue|explain.*|give me an example.*|what about .*|make (?:it|that) .*|and then.*|can you elaborate.*)");
            if ((followUp && previousView == null) || answerText.matches("(?:why should |how should i arrange|give me (?:tips|advice)|how (?:can|should|do) i (?:improve|increase|reduce|grow|organize|manage|attract|start)|suggest (?:ways|ideas)|tell me a joke|help me plan|i need advice.*|let's talk.*|i am (?:worried|struggling).*|business is slow.*).*")) {
                String advice=conversation.advice(ctx.dialogue,text,ctx.language,sarvam);
                reply(ctx,advice,null,voice);
                return;
            }
            String previous = ctx.lastProduct;
            ctx.memory.product = previous;
            String customer = ctx.memory.customerId;
            String answerFromRecords = questions.answer(ctx.shopId,answerText,ctx.memory);
            if (answerFromRecords != null) {
                ctx.lastProduct = ctx.memory.product;
                reply(ctx,answerFromRecords,ctx.memory.page==null?null:Map.of("kind","navigate","page",ctx.memory.page),voice);
                return;
            }
            try {
                ctx.repayment = draftsService.repayment(ctx.shopId,answerText,customer);
                if (ctx.repayment!=null) {
                    reply(ctx,ctx.repayment.review(),Map.of("kind","repayment","ready",ctx.repayment.method()!=null),voice);
                    return;
                }
                if (has(answerText,"add|adding|restock") && has(answerText,"inventory|stock|kg|g|l")
                        && !has(answerText,"and|or|how|what|if|sold|sale")) {
                    var line=draftsService.line(ctx.shopId,answerText);
                    if (line!=null) {
                        var p=line.product();
                        ctx.stock=voiceBusinessTools.prepareStock(ctx.shopId,p.getName(),p.getUnit(),line.qty(),null);
                        priceIntent(ctx,answerText, false);
                        showStock(ctx,voice);
                        return;
                    }
                }
                var direct=draftsService.sale(ctx.shopId,answerText);
                if (direct!=null) {
                    if (!direct.isSuccess()) { reply(ctx,direct.getMessage(),null,voice); return; }
                    var card=objectMapper.createObjectNode().put("type","confirmation_card").put("spokenReply",direct.getMessage());
                    card.set("data",objectMapper.valueToTree(direct.getData()));
                    ctx.activeDraftId=card.at("/data/draftId").asText();
                    ctx.saleCard=card;
                    ctx.mode=null;
                    ctx.paid=null;
                    ctx.partial=false;
                    sendAnswer(ctx, card);
                    if (voice) speakDraft(ctx,text,direct.getMessage());
                    return;
                }
            } catch (IllegalArgumentException invalid) {
                reply(ctx,invalid.getMessage(),null,voice);
                return;
            }
            if (previous!=null && answerText.matches("(?:\\d+(?:\\.\\d+)?\\s*(?:kg|l) )?(?:price|rate|dhara|dara)(?: of it)?")) {
                var info=voiceBusinessTools.checkInventoryAndPrice(ctx.shopId,previous);
                String message=info.getMessage();
                if (info.isSuccess() && SarvamAIService.locale(ctx.language).equals("te-IN")
                        && info.getData() instanceof Map<?,?> facts && facts.get("unitPrice") instanceof BigDecimal price)
                    message=previous+" 1 "+facts.get("unit")+" \u0c27\u0c30 \u20b9"+fmt(price)+".";
                reply(ctx,message,info.getData(),voice);
                return;
            }
            ctx.lastProduct = null;
            var ledger = aiQueryService.ledgerTotal(ctx.shopId, answerText);
            if (ledger.isPresent()) {
                reply(ctx, ledger.get().getReply(), ledger.get().getData(), voice);
                return;
            }
            if (answerText.matches(".*\\b(it|its|that product|this product|that item)\\b.*")
                    && answerText.matches(".*\\b(price|left|stock|available|remaining|rate|quantity)\\b.*")
                    && !answerText.matches(".*\\b(add|sell|sold|change|set|remove)\\b.*")) {
                if (previous == null) {
                    reply(ctx, "Which product do you mean?", null, voice);
                } else {
                    var lookup = voiceBusinessTools.checkInventoryAndPrice(ctx.shopId, previous);
                    if (lookup.isSuccess()) ctx.lastProduct = previous;
                    reply(ctx, lookup.getMessage(), lookup.getData(), voice);
                }
                return;
            }
            if (!answerText.contains("yesterday") && answerText.contains("today") && (answerText.contains("report") || answerText.contains("overview"))) {
                report(ctx, voice);
                return;
            }
            var tools = sarvamToolRegistry.buildToolsArray();
            String request = previousView == null || GroqConversation.possibleWrite(command) ? command
                    : "Previous read-only inventory view: " + previousView + ". Resolve follow-ups only. Current request: " + command;
            JsonNode calls = conversation.selectRead(request,previous,tools,() -> sarvam.selectTool(request,tools));
            if ("generalAdvice".equals(calls.at("/0/function/name").asText())) {
                reply(ctx,conversation.advice(ctx.dialogue,text,ctx.language,sarvam),null,voice);
                return;
            }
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
                reply(ctx,"Which products or operation should I check? Please include the full product names.",null,voice);
                return;
            }
            if (calls.size() > 0) {
                JsonNode selected = drafts.isEmpty() ? calls.get(0) : drafts.getFirst();
                JsonNode fn = selected.path("function");
                JsonNode arguments = objectMapper.readTree(fn.path("arguments").asText());
                if ("inventoryOverview".equals(fn.path("name").asText())) {
                    InventoryView view;
                    try {
                        view = InventoryView.valueOf(arguments.path("view").asText());
                    } catch (IllegalArgumentException invalid) {
                        reply(ctx, "Do you want current quantities, minimum levels or low-stock items?", null, voice);
                        return;
                    }
                    reply(ctx, questions.inventoryAnswer(ctx.shopId, view, ctx.memory), null, voice);
                    return;
                }
                if ("prepareStock".equals(fn.path("name").asText())) {
                    try {
                        var quantity = arguments.path("quantity");
                        var price = arguments.path("price");
                        var stockName=arguments.path("name").asText("").trim();
                        if (stockName.isBlank() || (!answerText.contains(normalize(stockName)) && questions.matches(ctx.shopId,answerText).isEmpty()))
                            throw new IllegalArgumentException("Which product should I add?");
                        ctx.stock = voiceBusinessTools.prepareStock(ctx.shopId, stockName,
                                arguments.path("unit").asText("").trim(), quantity.isNumber() ? quantity.decimalValue() : null,
                                null);
                        priceIntent(ctx,answerText,false);
                        if (price.isNumber() && ctx.stock.price()==null && ctx.proposedPrice==null
                                && has(answerText,"selling|sell")) setPrice(ctx,price.decimalValue());
                        showStock(ctx, voice);
                    } catch (IllegalArgumentException bad) {
                        reply(ctx, bad.getMessage(), null, voice);
                    }
                    return;
                }
                if ("querySalesSummary".equals(fn.path("name").asText())
                        && "today".equalsIgnoreCase(arguments.path("period").asText("today"))) {
                    report(ctx, voice);
                    return;
                }
                // Keep an incomplete payment inside the review conversation.
                BigDecimal offered = null;
                if (SarvamToolRegistry.FN_CALCULATE_SALE.equals(fn.path("name").asText())
                        && arguments instanceof ObjectNode args) {
                    String mode = args.path("paymentMode").asText("");
                    if (mode.isBlank() && args.path("claimedAmount").isNumber()) {
                        offered = args.remove("claimedAmount").decimalValue();
                    } else if (("CASH".equalsIgnoreCase(mode) || "UPI".equalsIgnoreCase(mode))
                            && !args.hasNonNull("claimedAmount")) {
                        args.remove("paymentMode");
                    }
                }
                ObjectNode turn = objectMapper.createObjectNode();
                turn.putArray("functionCalls").addObject().put("id", selected.path("id").asText())
                        .put("name", fn.path("name").asText())
                        .set("args", arguments);
                var result = sarvamToolDispatcher.dispatchToolCalls(ctx.shopId, ctx.userId, turn, text);
                for (ObjectNode event : result.getFrontendEvents()) {
                    if ("error".equals(event.path("type").asText())) {
                        String reason=event.path("message").asText();
                        if (reason.isBlank() || reason.contains("rgument") || reason.contains("items") || reason.contains("Item at index"))
                            reason="Is this a sale or a repayment? Please repeat the customer, item or payment amount, and method.";
                        reply(ctx,reason,null,voice);
                        return;
                    }
                    if ("confirmation_card".equals(event.path("type").asText())) {
                        ctx.activeDraftId = event.at("/data/draftId").asText();
                        ctx.saleCard = event;
                        ctx.paid = offered != null && offered.signum() > 0 && offered.scale() <= 2
                                && offered.compareTo(event.at("/data/totalAmount").decimalValue()) <= 0 ? offered : null;
                        ctx.mode = null;
                        ctx.partial = false;
                        if ("PENDING".equals(event.at("/data/paymentMode").asText())) {
                            event.put("spokenReply", "Bill for " + event.at("/data/customerName").asText()
                                    + " is " + fmt(event.at("/data/totalAmount").decimalValue())
                                    + " rupees. Paid fully, partially, or on Khata? Say full cash, full UPI, or the amount paid and method.");
                        }
                        if (ctx.paid != null) {
                            event.put("spokenReply", "Received " + fmt(ctx.paid) + " rupees. Was that cash or UPI?");
                        }
                        sendAnswer(ctx, event);
                        // Confirmation must not queue behind localization or speech synthesis.
                        if (voice) speakDraft(ctx, text, event.path("spokenReply").asText());
                        return;
                    }
                    sendAnswer(ctx, event);
                }
                if (!result.getFrontendEvents().isEmpty()) return;
                JsonNode facts = result.getSarvamToolResponse().at("/toolResponse/functionResponses/0/response");
                String answer = facts.path("message").asText();
                if (facts.path("success").asBoolean()) {
                    if (has(answerText,"balance|debt|khata|owes|owe|due") && facts.hasNonNull("customerId"))
                        ctx.memory.customerId=facts.path("customerId").asText();
                    if (facts.hasNonNull("productName")) ctx.lastProduct = facts.get("productName").asText();
                    else if (facts.path("products").size() == 1)
                        ctx.lastProduct = facts.at("/products/0/productName").asText(null);
                    String localized = SarvamAIService.locale(ctx.language).equals("en-IN") ? null : sarvam.generateGroundedResponse(text, fn.path("name").asText(),
                            answer, ctx.language);
                    if (localized != null && !wrongScript(ctx,localized)) answer = localized;
                }
                reply(ctx, answer, facts, voice);
                return;
            }
            text = command;
        }
        AiQueryResponse query = aiQueryService.executeQuery(ctx.shopId, text, ctx.language);
        if ("INVENTORY_CHECK".equals(query.getQueryType())
                && query.getData() instanceof com.dukaanai.backend.dto.ProductDtos.ProductDto product)
            ctx.lastProduct = product.getName();
        if ("CREATE_SALE".equals(query.getQueryType())) {
            reply(ctx, "No sale saved. Repeat the sale with the customer, quantity, unit and payment, or use Sales.", null, voice);
            return;
        }
        reply(ctx, query.getReply(), query.getData(), voice);
    }

    // Corrections rebuild a new draft at catalog prices. Never reuse a payment
    // amount or confirmation token from a bill whose quantity has changed.
    private void correctQuantity(ClientSessionContext ctx, String command, boolean voice) {
        var data = ctx.saleCard.path("data");
        var lines = data.path("items");
        com.dukaanai.backend.service.BillCorrection change;
        try {
            change = com.dukaanai.backend.service.BillCorrection.parse(lines, command, correctionNames.names(ctx.shopId));
        } catch (IllegalArgumentException unclear) {
            reply(ctx, unclear.getMessage(), null, voice);
            return;
        }
        applyCorrection(ctx,command,voice,change);
    }

    private void applyCorrection(ClientSessionContext ctx, String command, boolean voice,
                                 com.dukaanai.backend.service.BillCorrection change) {
        var data = ctx.saleCard.path("data");
        if (change.unchanged()) {
            String total=fmt(data.path("totalAmount").decimalValue());
            reply(ctx, SarvamAIService.locale(ctx.language).equals("te-IN")
                    ? "ఆ పరిమాణం ఇప్పటికే బిల్లులో ఉంది. మొత్తం ₹"+total+". బిల్లు ఇంకా సేవ్ కాలేదు."
                    : "That quantity is already on the bill. Total ₹"+total+". Still unsaved.",null,voice);
            return;
        }
        var revised = voiceBusinessTools.calculateSale(ctx.shopId, data.path("customerName").asText(),
                change.items(), "PENDING", null, command);
        if (!revised.isSuccess()) {
            reply(ctx, revised.getMessage() + " Original bill unchanged.", null, voice);
            return;
        }
        voiceBusinessTools.cancelSaleDraft(ctx.shopId, ctx.activeDraftId);
        ObjectNode card = objectMapper.createObjectNode().put("type","confirmation_card")
                .put("spokenReply", change.summary() + "Previous total " + fmt(data.path("totalAmount").decimalValue()) + " rupees. " + "New total ₹" + fmt(objectMapper.valueToTree(revised.getData()).path("totalAmount").decimalValue()) + ". Was it paid fully, partially or on Khata?");
        card.set("data", objectMapper.valueToTree(revised.getData()));
        ctx.activeDraftId = card.at("/data/draftId").asText();
        ctx.saleCard = card;
        ctx.paid = null;
        ctx.mode = null;
        ctx.partial = false;
        sendAnswer(ctx, card);
        if (voice) speakDraft(ctx, command, card.path("spokenReply").asText());
    }

    private boolean decision(ClientSessionContext ctx, String text, boolean voice) {
        if (has(text,"don't|do not|never|sold|sale to|cancel|confirm|record|add|remove")) return false;
        if (has(text,"close the day|close today|cash drawer|daily closing|close my shop|day close|closing report|reconcile payments|close shop|close the shop")) {
            var day=java.time.LocalDate.now(INDIA);
            var summary=closing.read(ctx.shopId,day);
            var cash=summary.cashSales().add(summary.repayments());
            var count=summary.claims().stream().filter(c -> !c.matched()).count();
            reply(ctx,"Today's cash collections are "+fmt(cash)+" rupees including "+fmt(summary.repayments())
                    +" in cash repayments. "+count+" UPI payments need checking. Enter the drawer count to compare.",
                    Map.of("kind","closing","summary",summary),voice);
            return true;
        }
        if (!has(text,"purchase plan|shopping list|reorder plan|restock|replenish|buy|purchase")
                || !has(text,"budget|shopping list|purchase plan|reorder plan|should i buy|can i buy|should i restock|can i restock|should i replenish|should i purchase|to purchase stock")) return false;
        var value=java.util.regex.Pattern.compile("(?:\\u20b9|rs[.]?|inr|budget(?: of)?|with|under|have)\\s*([0-9]+(?:[.][0-9]{1,2})?)\\b|([0-9]+(?:[.][0-9]{1,2})?)\\s*(?:rupees|rs|inr)\\b").matcher(text.replaceAll("(?<=\\d),(?=\\d)",""));
        if (!value.find()) {
            reply(ctx,"What is your budget? Say plan a purchase with a budget of 500 rupees.",
                    Map.of("kind","purchase","budget",0),voice);
            return true;
        }
        BigDecimal budget=new BigDecimal(value.group(1)==null ? value.group(2) : value.group(1));
        if (value.find() || budget.compareTo(new BigDecimal("10000000"))>0) {
            reply(ctx,"Please specify one purchase budget up to one crore rupees.",null,voice);
            return true;
        }
        var plan=planner.plan(ctx.shopId,budget,7,Map.of());
        var picks=plan.lines().stream().filter(l -> l.buy()>0).toList();
        String names=picks.stream().limit(4).map(l -> l.name()+" "+l.buy()+" packs").collect(java.util.stream.Collectors.joining(", "));
        String message=picks.isEmpty() ? "No packs suggested. Review costs, history and budget."
                : "For seven days, "+names+(picks.size()>4?" and more":"")+". Total "+fmt(plan.spent())+" rupees.";
        reply(ctx,message+" No order placed.",Map.of("kind","purchase","budget",budget),voice);
        return true;
    }

    private void report(ClientSessionContext ctx, boolean voice) {
        var data = voiceBusinessTools.todayReport(ctx.shopId);
        String briefing = "Today: " + data.get("count") + " bills, " + data.get("total") + " rupees in sales, "
                + data.get("received") + " received and " + data.get("due") + " on credit at checkout. This excludes later repayments.";
        if (!"en-IN".equals(SarvamAIService.locale(ctx.language))) {
            var localized = sarvam.generateGroundedResponse("Translate this daily report", "Daily report", briefing, ctx.language);
            if (localized != null && !wrongScript(ctx,localized)) briefing = localized;
        }
        reply(ctx, briefing, data, voice);
    }

    private boolean wrongScript(ClientSessionContext ctx,String s) {
        return SarvamAIService.locale(ctx.language).equals("te-IN") && s.codePoints().anyMatch(c -> c>=0x0B80 && c<=0x0BFF);
    }

    private void repaymentTurn(ClientSessionContext ctx,String answer,boolean voice) {
        var r=ctx.repayment;
        if (answer.matches("(?:please )?cancel(?: (?:repayment|payment|it|draft))?") || java.time.Instant.now().isAfter(r.expiry())) {
            ctx.repayment=null;
            reply(ctx,"No payment recorded.",null,voice);
        } else if (answer.matches("confirm (repayment|payment)") && r.method()!=null) {
            ctx.repayment=null;
            try { reply(ctx,draftsService.save(ctx.shopId,r),Map.of("kind","repayment_saved"),voice); }
            catch (IllegalArgumentException e) { reply(ctx,"Check the current Khata balance and start again.",null,voice); }
        } else {
            if (answer.matches("cash|upi")) ctx.repayment=r.method(answer.toUpperCase(Locale.ROOT));
            reply(ctx,ctx.repayment.review(),Map.of("kind","repayment","ready",ctx.repayment.method()!=null),voice);
        }
    }

    private void setPrice(ClientSessionContext ctx,BigDecimal value) {
        var d=ctx.stock;
        if (value==null || value.signum()<=0 || value.scale()>2 || value.precision()>12) return;
        ctx.stock=new StockDraft(d.id(),d.name(),d.unit(),d.quantity(),value,d.productId(),d.previousPrice(),d.expires());
        ctx.proposedPrice=null;
    }

    private void priceIntent(ClientSessionContext ctx,String q,boolean followUp) {
        var d=ctx.stock;
        if (!followUp) ctx.proposedPrice=null;
        if (has(q,"unchanged|current|existing|same price")) {
            setPrice(ctx,d.previousPrice());
            return;
        }
        if (has(q,"cost|purchase|buying")) {
            ctx.proposedPrice=null;
            return;
        }
        var m=java.util.regex.Pattern.compile("(?:\\b(?:at|price|is|to) |^|\\u20b9)(?:rs\\.? *)?\\s*(\\d{1,8}(?:\\.\\d{1,2})?)(?=\\s*(?:rupees?|per|/|$|[;,]))").matcher(q);
        BigDecimal offered=m.find()?new BigDecimal(m.group(1)):ctx.proposedPrice;
        if (offered==null) return;
        if (has(q,"selling|sell|retail") || (followUp && ctx.proposedPrice==null)
                || (d.previousPrice()!=null && d.previousPrice().compareTo(offered)==0)) setPrice(ctx,offered);
        else ctx.proposedPrice=offered;
    }

    private void showStock(ClientSessionContext ctx, boolean voice) {
        var d = ctx.stock;
        String prompt;
        if (d.price()==null) prompt=ctx.proposedPrice==null
                ? "What selling price per "+d.unit()+" should I use for "+d.name()+"? I can only record selling prices."
                : "Is "+fmt(ctx.proposedPrice)+" rupees per "+d.unit()+" your cost or selling price? Say selling price or keep current price.";
        else {
            String change=d.previousPrice()!=null && d.previousPrice().compareTo(d.price())!=0
                    ? " Change selling price from "+fmt(d.previousPrice())+" to " : " Selling price ";
            prompt=(d.productId()==null ? "Create a new product and add " : "Add ")+fmt(d.quantity())+" "+d.unit()+" of "+d.name()+"?"+change+fmt(d.price())+" rupees per "+d.unit()+". Say confirm stock or cancel.";
        }
        reply(ctx, prompt, Map.of("kind", "stock", "draft", d), voice);
    }

    private void stockTurn(ClientSessionContext ctx, String answer, boolean voice) {
        var d = ctx.stock;
        if (answer.matches("(?:please )?cancel(?: (?:stock|it|draft))?") || d.expires() < System.currentTimeMillis()) {
            ctx.stock = null;
            reply(ctx, "No stock added.", Map.of("kind", "cancelled"), voice);
        } else if (d.price()==null) {
            priceIntent(ctx,answer,true);
            showStock(ctx,voice);
        } else if (d.price() != null && answer.matches("confirm( stock)?")) {
            ctx.stock = null;
            try {
                var saved = voiceBusinessTools.addStock(ctx.shopId, d);
                reply(ctx, saved.getName() + " updated. Stock is now " + saved.getQuantity() + " " + saved.getUnit()
                        + ".", Map.of("kind", "stock_saved", "product", saved), voice);
            } catch (IllegalArgumentException invalid) {
                reply(ctx, invalid.getMessage(), Map.of("kind", "cancelled"), voice);
            }
        } else showStock(ctx, voice);
    }

    private record Tender(String mode,BigDecimal amount) {}

    private static Tender draftTender(String text,BigDecimal total) {
        if (has(text,"unpaid|not paid|not fully|no cash|not cash|no upi|not upi|khata|credit|without|didn't|did not|never|or|instead")
                || text.matches(".*(?:do not|don't|don’t) (?:mark|assume|select|take|accept|use).*")
                || text.matches(".*(?:లేదు|కాదు|నగదు వద్దు|नहीं).*")) return null;
        boolean cash=has(text,"cash") || text.contains("నగదుకు") || text.contains("నగదు చెల్లించారు");
        boolean upi=has(text,"upi");
        if (cash==upi) return null;
        String mode=cash?"CASH":"UPI";
        var amount=java.util.regex.Pattern.compile("\\b(?:received|paid) (?:₹|rs[.]? *)?([0-9]+(?:[.][0-9]{1,2})?)(?![.0-9])").matcher(text);
        if (amount.find()) {
            var paid=new BigDecimal(amount.group(1));
            return !amount.find() && paid.signum()>0 && paid.compareTo(total)<=0 ? new Tender(mode,paid) : null;
        }
        if (has(text,"partial|partially|remaining|balance")) return null;
        return has(text,"cash sale|upi sale|paid fully|fully paid|full cash|full upi|paid in cash")
                || text.contains("నగదుకు") || text.contains("పూర్తిగా నగదు") ? new Tender(mode,total) : null;
    }

    private static String paymentChoice(String raw) {
        String choice=raw.replaceFirst("[.,; ]+(?:do not save(?: it)?(?: yet)?|ఇంకా సేవ్ చేయవద్దు|अभी सेव मत करो)$","");
        if (choice.matches("(?:paid |pay )?(?:full|fully)(?: in)? cash|cash in full|పూర్తిగా నగదు(?: చెల్లించారు)?|మొత్తం నగదు|पूरा नकद")) return "full cash";
        if (choice.matches("(?:paid )?(?:full|fully)(?: by)? upi|పూర్తిగా యూపీఐ")) return "full upi";
        return null;
    }

    private void paymentTurn(ClientSessionContext ctx, String answer, boolean voice) {
        if (answer.matches("(?:please )?cancel(?: (?:sale|it|draft))?")) {
            handleSaleCancellation(ctx, ctx.activeDraftId);
            return;
        }
        boolean pending = "PENDING".equals(ctx.saleCard.at("/data/paymentMode").asText());
        if (answer.matches("confirm( sale)?") && (!pending || ctx.mode != null)) {
            handleSaleConfirmation(ctx, ctx.activeDraftId, ctx.mode == null ? "" : ctx.mode, ctx.paid);
            return;
        }
        if (!pending) {
            reply(ctx, "Review the bill and say confirm sale or cancel.", null, voice);
            return;
        }
        BigDecimal total = ctx.saleCard.at("/data/totalAmount").decimalValue();
        ctx.mode = null;
        if (answer.matches(".*\\b(not|no|never|didn't|don't|without)\\b.*")) {
            ctx.paid = null;
            reply(ctx, "Please clarify the amount received or say Khata for full credit.", null, voice);
            return;
        }
        String words = answer.replaceAll("(?<=\\d),(?=\\d{3}\\b)", "").replaceAll("[,\\u20b9]", " ").replaceAll("\\s+", " ").trim();
        if (words.matches("(on |full )?(khata|credit)|unpaid")) {
            ctx.mode = "KHATA";
            ctx.paid = null;
        } else {
            var amount = java.util.regex.Pattern.compile("(?<![\\w.-])[0-9]+(?:\\.[0-9]{1,2})?(?![\\w.])").matcher(words);
            if (amount.find()) {
                var value = new BigDecimal(amount.group());
                if (amount.find() || value.signum() <= 0 || value.compareTo(total) > 0) {
                    ctx.paid = null;
                    reply(ctx, "Give one amount received up to " + total + " rupees.", null, voice);
                    return;
                }
                ctx.paid = value;
                ctx.partial = value.compareTo(total) < 0;
            } else if (words.contains("partial")) {
                ctx.paid = null;
                ctx.partial = true;
            } else if (words.contains("full")) {
                ctx.paid = total;
                ctx.partial = false;
            }
            if (ctx.paid == null) {
                reply(ctx, ctx.partial ? "How much did they pay? Say the amount and cash or UPI."
                        : "Did they pay fully, partially or on Khata?", null, voice);
                return;
            }
            boolean cash = words.matches(".*\\bcash\\b.*"), upi = words.matches(".*\\bupi\\b.*");
            if (cash == upi) {
                reply(ctx, "Was the payment by cash or UPI?", null, voice);
                return;
            }
            ctx.mode = cash ? "CASH" : "UPI";
        }
        var received = ctx.paid == null ? BigDecimal.ZERO : ctx.paid;
        reply(ctx, paymentSummary(ctx.language,ctx.mode,received,total),
                Map.of("kind", "payment", "mode", ctx.mode, "paid", received), voice);
    }

    private static String paymentSummary(String language,String mode,BigDecimal received,BigDecimal total) {
        String amount=fmt(received), due=fmt(total.subtract(received));
        if ("te-IN".equals(SarvamAIService.locale(language))) {
            String method=switch (mode) {
                case "CASH" -> "నగదు";
                case "UPI" -> "యూపీఐ";
                default -> "ఖాతా";
            };
            return method+" ద్వారా అందిన మొత్తం ₹"+amount+". బాకీ ₹"+due+". ఇంకా సేవ్ కాలేదు. బిల్లును నిర్ధారించండి లేదా రద్దు చేయండి.";
        }
        return mode + ". Received " + amount + " rupees, " + due + " due. Say confirm sale or cancel.";
    }

    private void reply(ClientSessionContext ctx, String text, Object data, boolean voice) {
        if (text==null || text.isBlank()) text="Please repeat the product or customer and what you want to do.";
        if (wrongScript(ctx,text)) text="\u0c26\u0c2f\u0c1a\u0c47\u0c38\u0c3f \u0c2e\u0c30\u0c4b\u0c38\u0c3e\u0c30\u0c3f \u0c1a\u0c46\u0c2a\u0c4d\u0c2a\u0c02\u0c21\u0c3f.";
        ObjectNode reply = objectMapper.createObjectNode().put("type", "reply").put("spokenReply", text);
        reply.set("data", objectMapper.valueToTree(data));
        sendAnswer(ctx, reply);
        if (voice) speak(ctx, text);
        else sendState(ctx.webSocketSession, "READY");
    }

    private void speakDraft(ClientSessionContext ctx, String request, String summary) {
        String id = ctx.activeDraftId;
        String language = ctx.language;
        Thread.startVirtualThread(() -> {
            try {
                String translated = SarvamAIService.locale(language).equals("en-IN")
                        || (SarvamAIService.locale(language).equals("te-IN") && summary.startsWith("బిల్లు మొత్తం")) ? null
                        : sarvam.generateGroundedResponse(request, "Draft awaiting confirmation", summary, language);
                if (!id.equals(ctx.activeDraftId)) return;
                String audio = sarvam.synthesize(translated == null || wrongScript(ctx,translated) ? summary : translated, language);
                if (id.equals(ctx.activeDraftId) && audio != null && !audio.isBlank()) {
                    sendMessage(ctx.webSocketSession, objectMapper.createObjectNode()
                            .put("type", "audio_out").put("followUp", true).put("draftId", id).put("data", audio));
                }
            } catch (RuntimeException ex) {
                log.warn("Draft audio unavailable, keeping the review card");
            }
        });
    }

    private void speak(ClientSessionContext ctx, String text) {
        try {
            // Reuse only identical speech on this socket, after recomputing the live answer.
            String key=ctx.language+"|"+text;
            String audio = key.equals(ctx.lastSpeechKey) ? ctx.lastSpeech : sarvam.synthesize(text, ctx.language);
            if (audio!=null && !audio.isBlank() && audio.length()<256000) {
                ctx.lastSpeech=audio;
                ctx.lastSpeechKey=key;
            }
            if (audio.isBlank()) throw new IllegalStateException();
            sendMessage(ctx.webSocketSession, objectMapper.createObjectNode().put("type", "audio_out").put("followUp", ctx.activeDraftId != null || ctx.stock != null || ctx.repayment != null).put("data", audio));
        } catch (RuntimeException ex) {
            log.warn("Sarvam audio unavailable, keeping the text reply");
            sendState(ctx.webSocketSession, ctx.activeDraftId == null ? "READY" : "CONFIRMATION_REQUIRED");
        }
    }

    private void handleSaleConfirmation(ClientSessionContext ctx, String draftId, String paymentMode, BigDecimal amount) {
        sendState(ctx.webSocketSession, "PROCESSING");
        ToolExecutionResult result = voiceBusinessTools.finalizeSale(ctx.shopId, ctx.userId, draftId, paymentMode, amount);

        if (result.isSuccess()) {
            ctx.activeDraftId = null;

            ObjectNode resp = objectMapper.createObjectNode();
            resp.put("type", "sale_finalized");
            resp.put("spokenReply", result.getMessage());
            resp.set("data", objectMapper.valueToTree(result.getData()));
            sendAnswer(ctx, resp);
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
        sendAnswer(ctx, cancelNode);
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

    // A read must never reset a microphone stream, draft, or confirmation in progress.
    private void sendHistory(ClientSessionContext ctx, JsonNode request) {
        var response = objectMapper.createObjectNode().put("type", "history_page")
                .put("requestId", request.path("requestId").asLong());
        try {
            String date = request.path("date").asText("");
            var page = history.read(ctx.shopId, ctx.userId, date.isBlank() ? null : java.time.LocalDate.parse(date),
                    request.path("before").asText(null));
            response.set("page", objectMapper.valueToTree(page));
        } catch (RuntimeException unavailable) {
            log.warn("Assistant history read failed: {}", unavailable.getClass().getSimpleName());
            response.put("unavailable", true);
        }
        sendMessage(ctx.webSocketSession, response);
    }

    private void sendAnswer(ClientSessionContext ctx, ObjectNode event) {
        String answer = event.path("spokenReply").asText(event.path("message").asText());
        if (ctx.question != null && !answer.isBlank()) {
            var subjects = ctx.subjects;
            if ("confirmation_card".equals(event.path("type").asText())) {
                var data = event.path("data");
                var lines = data.path("items");
                subjects = Map.of("customer",data.path("customerName").asText(),
                        "product", lines.size()==1 ? lines.path(0).path("productName").asText() : "");
            } else if ("sale_cancelled".equals(event.path("type").asText())) {
                subjects = Map.of("customer","","product","");
            }
            ctx.recent.remember(ctx.question,answer,subjects);
            ctx.subjects = Map.of();
            var turn = history.save(ctx.shopId, ctx.userId, ctx.question, answer, ctx.voiceQuestion);
            if (turn != null) event.set("turnRecord", objectMapper.valueToTree(turn));
            else event.put("historyUnavailable", true);
            ctx.question = null;
        }
        sendMessage(ctx.webSocketSession, event);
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
