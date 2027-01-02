package com.dukaanai.backend.websocket;

import com.dukaanai.backend.security.JwtTokenProvider;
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
    private final ObjectMapper objectMapper;
    private final ShopDrafts draftsService;
    private final com.dukaanai.backend.service.PurchasePlanner planner;
    private final com.dukaanai.backend.service.DailyClose closing;
    private final com.dukaanai.backend.service.CorrectionNames correctionNames;
    private final com.dukaanai.backend.service.ConversationHistory history;
    private final ShopIntent intents;

    @Value("${dukaanai.ai.provider:sarvam}")
    private String provider = "sarvam";

    private final Map<String, ClientSessionContext> activeSessions = new ConcurrentHashMap<>();
    private static final int MAX_AUDIO = 28 * 16000 * 2;

    private static final class TurnSocket extends org.springframework.web.socket.handler.WebSocketSessionDecorator {
        final long turn;
        TurnSocket(WebSocketSession source,long turn) { super(source); this.turn=turn; }
    }

    private static class ClientSessionContext {
        long lastTurn=-1, recording=-1;
        String awaitingMethod;
        String shopId;
        String userId;
        String question;
        Map<String,String> subjects = Map.of();
        boolean voiceQuestion;
        WebSocketSession webSocketSession;
        volatile String activeDraftId;
        StockDraft stock;
        BigDecimal proposedPrice;
        final ShopIntent.Memory recent = new ShopIntent.Memory();
        ShopDrafts.Repayment repayment;
        ObjectNode saleCard;
        BigDecimal paid;
        String mode;
        String language = "en";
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
        readyMsg.put("type", "session_ready").put("turnProtocol",1);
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
    protected void handleTextMessage(WebSocketSession original, TextMessage message) {
        var state=activeSessions.get(original.getId());
        if(state==null) return;
        JsonNode frame;
        try { frame=objectMapper.readTree(message.getPayload()); }
        catch(Exception invalid) { sendError(original,"INVALID","Invalid message."); return; }
        if(frame==null) return;
        String event=frame.path("type").asText();
        WebSocketSession target=original;
        if ("interrupt".equals(event)) {
            // Legacy recorders reuse the same chunk ID after an untagged interrupt.
            if (!frame.has("cancelThrough") && state.recording>=0) state.lastTurn=state.recording-1;
            else state.lastTurn=Math.max(state.lastTurn,frame.path("cancelThrough").asLong(-1));
            state.recording=-1;
        } else if(frame.has("turn")) {
            long id=frame.path("turn").asLong(-1);
            boolean chunk="audio".equals(event);
            if(id<0 || id<state.lastTurn || id==state.lastTurn &&
                    !(id==state.recording && (chunk || "audio_end".equals(event)))) return;
            if(state.recording>=0 && id!=state.recording) state.resetAudio();
            state.lastTurn=id;
            state.recording=chunk?id:-1;
            target=new TurnSocket(original,id);
        } else if("audio_end".equals(event)) state.recording=-1;
        state.webSocketSession=target;
        dispatch(target,message);
    }

    private void dispatch(WebSocketSession session, TextMessage message) {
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
                ctx.awaitingMethod = null; ctx.mode = null;
                ctx.paid = null;
                String mode = node.path("mode").asText();
                if ("KHATA".equals(mode)) ctx.mode = mode;
                else if (("CASH".equals(mode) || "UPI".equals(mode)) && node.path("amount").isNumber()) {
                    var amount = node.path("amount").decimalValue();
                    var total = ctx.saleCard.at("/data/totalAmount").decimalValue();
                    if (amount.signum() > 0 && amount.scale() <= 2 && amount.compareTo(total) <= 0) {
                        ctx.mode = mode;
                        ctx.paid = amount;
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
                    // A card may confirm the tender already reviewed in this same session.
                    boolean reviewed=!node.has("paymentMode") && !node.has("amount") && ctx.mode!=null;
                    handleSaleConfirmation(ctx, id, reviewed ? ctx.mode : node.path("paymentMode").asText(""),
                            reviewed ? ctx.paid : node.has("amount") ? node.path("amount").decimalValue() : null);
                }
                else handleSaleCancellation(ctx, id);
                return;
            }
            if ("stock_decision".equals(type)) {
                if (!node.path("confirm").isBoolean()) return;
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
            try (var deadline = com.dukaanai.backend.service.impl.VoiceDeadline.start()) {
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
                if (text.isBlank()) {
                    sendError(session, "NO_SPEECH", "No speech detected. Please try again.");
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
            draft.put("kind","sale").put("customer", data.path("customerName").asText())
                    .put("total",data.path("totalAmount").decimalValue()).put("paymentMode",ctx.mode==null?ctx.awaitingMethod:ctx.mode)
                    .put("paid",ctx.paid);
            if (ctx.paid!=null) draft.put("due",data.path("totalAmount").decimalValue().subtract(ctx.paid));
            var lines = draft.putArray("items");
            for (var line : data.path("items")) {
                lines.addObject().put("name",line.path("productName").asText())
                        .put("unit",line.path("unit").asText()).set("qty",line.path("quantity"));
            }
        } else if (ctx.stock != null) {
            draft.put("kind","stock").put("name",ctx.stock.name()).put("qty",ctx.stock.quantity())
                    .put("unit",ctx.stock.unit()).put("proposedPrice",ctx.proposedPrice)
                    .put("currentPrice",ctx.stock.previousPrice()).put("sellingPrice",ctx.stock.price());
        } else if (ctx.repayment != null) {
            draft.put("kind","repayment").put("customer",ctx.repayment.name()).put("amount",ctx.repayment.amount());
        } else return "none";
        return draft.toString();
    }

    private boolean routeIntent(ClientSessionContext ctx, String text, boolean voice) {
        ctx.subjects=Map.of();
        ctx.recent.expire();
        boolean bill=ctx.activeDraftId!=null;
        String pending=pendingSummary(ctx);
        boolean busy=!"none".equals(pending);
        String request=text;
        var replySocket=ctx.webSocketSession;
        var plan=intents.plan(ctx.shopId,request,ctx.language,ctx.recent.snapshot(),pending,
                partial -> { if(!busy && !ShopIntent.unverified(partial)) sendMessage(replySocket,objectMapper.createObjectNode()
                        .put("type","reply_preview").put("text",partial)); });
        if(plan==null || !plan.isObject()) return false;
        String op=plan.path("op").asText();
        if ("unavailable".equals(op)) {
            reply(ctx, "I couldn’t get an answer just now. Nothing was saved. Could you try again?", null, voice);
            return true;
        }
        try {
            if (op.equals("clearMemory")) {
                ctx.recent.clear();
                ctx.question=null;
                reply(ctx,"Conversation cleared.",null,voice);
                return true;
            }
            if (op.equals("navigate")) {
                if (busy) throw new IllegalArgumentException("Finish or cancel the pending draft before leaving.");
                reply(ctx,"Opening inventory.",Map.of("kind","navigate","page","inventory"),voice);
                return true;
            }
            if (op.equals("closing") || op.equals("purchase")) return decision(ctx,plan,voice);
            if (op.equals("report") && plan.path("daysAgo").canConvertToInt() && plan.path("daysAgo").isIntegralNumber() && plan.path("daysAgo").longValue()==0) {
                report(ctx,voice);
                return true;
            }
            String answer=intents.read(ctx.shopId,plan);
            if(answer!=null){
                ctx.subjects = ShopIntent.Memory.readSubjects(plan);
                reply(ctx,intents.render(answer,ctx.language),null,voice);
                return true;
            }
            if(op.equals("draftStatus") || ShopIntent.unverified(plan.path("answer").asText(""))) {
                String status=ctx.stock!=null?"Stock draft only, not saved. Review the amount and price before confirming.":
                        bill?"Sale draft only, not saved. Review the bill before confirming.":
                        ctx.repayment!=null?"Repayment draft only, not saved. Review the payment before confirming.":
                        "No open draft. Check Activity for completed transactions.";
                reply(ctx,status,ctx.stock==null?null:Map.of("kind","stock","draft",ctx.stock),voice);
                return true;
            }
            if(op.equals("advice") || op.equals("clarify")){
                if (op.equals("advice")) ctx.subjects=Map.of("aside","true");
                if (!busy && op.equals("clarify"))
                    ctx.subjects=Map.of("awaitingProduct",intents.clarificationProduct(ctx.shopId,text));
                String response=plan.path("answer").asText("").trim();
                if(response.isEmpty())return false;
                reply(ctx,response,ctx.stock==null?null:Map.of("kind","stock","draft",ctx.stock),voice);
                return true;
            }
            if (busy) {
                if (op.equals("cancel")) {
                    if (bill) handleSaleCancellation(ctx,ctx.activeDraftId);
                    else if(ctx.stock!=null) stockTurn(ctx,"cancel",voice);
                    else repaymentTurn(ctx,"cancel",voice);
                    return true;
                }
                if (op.equals("confirm")) {
                    // A model plan cannot authorize a write. Require a separate exact approval.
                    String approval=text.strip().toLowerCase(Locale.ROOT);
                    if (bill && Set.of("confirm","confirm sale").contains(approval) && ctx.mode!=null)
                        handleSaleConfirmation(ctx,ctx.activeDraftId,ctx.mode,ctx.paid);
                    else if (ctx.stock!=null && approval.equals("confirm stock")) stockTurn(ctx,"confirm",voice);
                    else if (ctx.repayment!=null && Set.of("confirm repayment","confirm payment").contains(approval))
                        repaymentTurn(ctx,"confirm repayment",voice);
                    else throw new IllegalArgumentException("Review the draft and use its confirmation control. Nothing saved.");
                    return true;
                }
                if (ctx.stock!=null && op.equals("stockPrice")) {
                    BigDecimal value=plan.path("keep").asBoolean()?ctx.stock.previousPrice()
                            :plan.has("price")?ShopIntent.number(plan.path("price"))
                            :plan.path("selling").asBoolean()?ctx.proposedPrice:null;
                    if(value==null) throw new IllegalArgumentException("What selling price per unit should I use?");
                    setPrice(ctx,value);
                    showStock(ctx,voice);
                    return true;
                }
                if (ctx.repayment!=null && op.equals("payment")) {
                    String method=plan.path("method").asText();
                    if(!Set.of("CASH","UPI").contains(method) || plan.has("amount") &&
                            ShopIntent.number(plan.get("amount")).compareTo(ctx.repayment.amount())!=0)
                        throw new IllegalArgumentException("Please verify the repayment amount and choose cash or UPI.");
                    repaymentTurn(ctx,method.toLowerCase(Locale.ROOT),voice);
                    return true;
                }
                if (bill && op.equals("payment")) {
                    var total=ctx.saleCard.at("/data/totalAmount").decimalValue();
                    String known=ctx.awaitingMethod!=null?ctx.awaitingMethod:ctx.mode;
                    if(!plan.hasNonNull("method") && known!=null && !"KHATA".equals(known))
                        ((ObjectNode)plan).put("method",known);
                    if(plan.has("due") && !plan.has("amount"))
                        ((ObjectNode)plan).put("amount",total.subtract(ShopIntent.number(plan.get("due"))));
                    var payment=tender(plan,total,ctx.paid);
                    if (payment==null) {
                        ctx.paid=plan.has("amount")?ShopIntent.number(plan.get("amount")):
                                plan.path("full").asBoolean()?total:ctx.paid;
                        ctx.awaitingMethod=plan.path("method").asText(null); ctx.mode=null;
                        reply(ctx,ctx.paid==null?"How much was received?":"Was the payment by cash or UPI?",
                                Map.of("kind","payment","mode","","paid",ctx.paid==null?0:ctx.paid),voice);
                        return true;
                    }
                    ctx.awaitingMethod=null;
                    ctx.mode=payment.mode();
                    ctx.paid=payment.amount();
                    reply(ctx,paymentSummary(ctx.language,ctx.mode,ctx.paid,total),
                            Map.of("kind","payment","mode",ctx.mode,"paid",ctx.paid,"due",total.subtract(ctx.paid)),voice);
                    return true;
                }
                if (bill && (op.equals("correct") || op.equals("append"))) {
                    editBill(ctx,plan,text,voice);
                    return true;
                }
                throw new IllegalArgumentException("I kept your current draft. Which item or payment should I change?");
            }
            switch(op){
                case "sale","budgetSale" -> {
                    JsonNode items=plan.path("items");
                    if (op.equals("budgetSale")) {
                        var product=intents.product(ctx.shopId,plan);
                        var amount=ShopIntent.number(plan.path("amount"));
                        if (amount.signum()<=0 || amount.scale()>2 || product.getPrice().signum()<=0)
                            throw new IllegalArgumentException("Check the budget and selling price.");
                        var qty=amount.divide(product.getPrice(),3,java.math.RoundingMode.DOWN).stripTrailingZeros();
                        if(qty.signum()<=0 || qty.multiply(product.getPrice()).setScale(2,java.math.RoundingMode.HALF_UP).compareTo(amount)!=0
                                || (qty.scale()>0 && !Set.of("kg","g","l","litre","liter","ml").contains(product.getUnit().toLowerCase(Locale.ROOT))))
                            throw new IllegalArgumentException("That amount does not give an exact sellable quantity. How much should I bill?");
                        var line=objectMapper.createObjectNode().put("name",product.getName()).put("unit",product.getUnit()).put("qty",qty);
                        items=objectMapper.createArrayNode().add(line);
                    }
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
                        String amount=fmt(data.path("totalAmount").decimalValue());
                        String message="Walk-in".equals(customer) ? "That comes to ₹"+amount+"." : customer+"’s bill comes to ₹"+amount+".";
                        message+=" Did they pay fully, partially, or should I put it on Khata?";
                        if ("hi-IN".equals(SarvamAIService.locale(ctx.language)))
                            message="कुल ₹"+amount+" हुए। पूरे पैसे मिले, कुछ मिले या उधार लिखना है?";
                        var total=data.path("totalAmount").decimalValue();
                        Tender tender;
                        try { tender=tender(plan,total,null); }
                        catch (IllegalArgumentException invalid) {
                            voiceBusinessTools.cancelSaleDraft(ctx.shopId,data.path("draftId").asText());
                            throw invalid;
                        }
                        if (tender!=null) {
                            ((ObjectNode)data).put("selectedMode",tender.mode()).put("selectedAmount",tender.amount());
                            message=("hi-IN".equals(SarvamAIService.locale(ctx.language)) ? "कुल ₹"+amount+" हुए। "
                                    : "The bill comes to ₹"+amount+". ")+paymentSummary(ctx.language,tender.mode(),tender.amount(),total);
                        }
                        if(tender==null && "hi-IN".equals(SarvamAIService.locale(ctx.language)))
                            message="बिल ₹"+amount+" का है। पूरा भुगतान हुआ, कुछ मिला या उधार लिखें?";
                        if ("te-IN".equals(SarvamAIService.locale(ctx.language))) {
                            message="బిల్లు మొత్తం ₹"+fmt(total)+". "+
                                    (tender==null ? "పూర్తిగా చెల్లించారా, కొంత చెల్లించారా లేదా ఖాతాలో వేయాలా?"
                                            : paymentSummary(ctx.language,tender.mode(),tender.amount(),total));
                        }
                        var card=objectMapper.createObjectNode().put("type","confirmation_card").put("spokenReply",message);
                        card.set("data",data);
                        ctx.saleCard=card;
                        ctx.activeDraftId=data.path("draftId").asText();
                        ctx.paid=tender!=null?tender.amount():plan.has("amount")?ShopIntent.number(plan.get("amount")):
                                plan.path("full").asBoolean()?total:null;
                        if(tender==null && ctx.paid!=null) ((ObjectNode)data).put("selectedAmount",ctx.paid);
                        ctx.awaitingMethod=tender==null?plan.path("method").asText(null):null;
                        ctx.mode=tender==null?null:tender.mode();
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
                    if (ctx.stock.previousPrice()!=null && plan.path("keep").asBoolean())
                        setPrice(ctx,ctx.stock.previousPrice());
                    else if (price!=null && (plan.path("selling").asBoolean()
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
        if (!routeIntent(ctx,text,voice))
            reply(ctx,"I could not verify that request. Nothing was saved.",null,voice);
    }

    private boolean namedAlias(String shop,String productId,String request) {
        var alias=correctionNames.names(shop).get(productId);
        return alias!=null && has(request.toLowerCase(Locale.ROOT),java.util.regex.Pattern.quote(alias));
    }

    private void editBill(ClientSessionContext ctx,JsonNode plan,String text,boolean voice) {
        var lines=ctx.saleCard.at("/data/items");
        if ("correct".equals(plan.path("op").asText())) {
            var item=ShopIntent.one(plan);
            var product=intents.product(ctx.shopId,item);
            if (lines.size()>1 && !intents.namesProduct(text,product)
                    && !namedAlias(ctx.shopId,product.getId(),text))
                throw new IllegalArgumentException("Which item on this bill should I change?");
            for(var line:lines) {
                if (line.path("productId").asText().equals(product.getId())) {
                    var qty=ShopIntent.quantity(item,line.path("unit").asText());
                    applyCorrection(ctx,text,voice,com.dukaanai.backend.service.BillCorrection.replace(lines,line,qty));
                    return;
                }
            }
            throw new IllegalArgumentException("Which item on this bill should I change?");
        }
        var revised=new ArrayList<Map<String,Object>>();
        var ids=new HashSet<String>();
        for (var line:lines) {
            ids.add(line.path("productId").asText());
            revised.add(Map.of("name",line.path("productName").asText(),"quantity",line.path("quantity").decimalValue(),
                    "unit",line.path("unit").asText()));
        }
        for(var item:plan.path("items")) {
            var p=intents.product(ctx.shopId,item);
            if (!ids.add(p.getId())) throw new IllegalArgumentException("That product is already on the bill. What total quantity should I use?");
            revised.add(Map.of("name",p.getName(),"quantity",ShopIntent.quantity(item,p.getUnit()),"unit",p.getUnit()));
        }
        if(revised.size()>30) throw new IllegalArgumentException("Please split this bill into smaller bills.");
        applyCorrection(ctx,text,voice,new com.dukaanai.backend.service.BillCorrection(revised,"Items added. ",false));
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
                .put("spokenReply", change.summary() + "That brings the bill from ₹" + fmt(data.path("totalAmount").decimalValue()) + " to ₹" + fmt(objectMapper.valueToTree(revised.getData()).path("totalAmount").decimalValue()) + ". How did they pay?");
        card.set("data", objectMapper.valueToTree(revised.getData()));
        ctx.activeDraftId = card.at("/data/draftId").asText();
        ctx.saleCard = card;
        ctx.paid = null;
        ctx.awaitingMethod = null; ctx.mode = null;
        sendAnswer(ctx, card);
        if (voice) speakDraft(ctx, command, card.path("spokenReply").asText());
    }

    private boolean decision(ClientSessionContext ctx, JsonNode instruction, boolean voice) {
        if (instruction.path("op").asText().equals("closing")) {
            var day=java.time.LocalDate.now(INDIA);
            var summary=closing.read(ctx.shopId,day);
            var cash=summary.cashSales().add(summary.repayments());
            var count=summary.claims().stream().filter(c -> !c.matched()).count();
            reply(ctx,"Today's cash collections are "+fmt(cash)+" rupees including "+fmt(summary.repayments())
                    +" in cash repayments. "+count+" UPI payments need checking. Enter the drawer count to compare.",
                    Map.of("kind","closing","summary",summary),voice);
            return true;
        }
        BigDecimal budget=ShopIntent.number(instruction.path("amount"));
        if (budget.signum()<=0 || budget.compareTo(new BigDecimal("10000000"))>0) {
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
        briefing=switch(SarvamAIService.locale(ctx.language)) {
            case "hi-IN" -> "आज "+data.get("count")+" बिल। बिक्री ₹"+data.get("total")+
                    ", मिले ₹"+data.get("received")+", उधार ₹"+data.get("due")+"। बाद के भुगतान शामिल नहीं हैं।";
            case "te-IN" -> "ఈరోజు "+data.get("count")+" బిల్లులు. అమ్మకాలు ₹"+data.get("total")+
                    ", అందినవి ₹"+data.get("received")+", బాకీ ₹"+data.get("due")+". తర్వాతి చెల్లింపులు ఇందులో లేవు.";
            default -> briefing;
        };
        reply(ctx, briefing, data, voice);
    }

    private boolean wrongScript(ClientSessionContext ctx,String s) {
        return SarvamAIService.locale(ctx.language).equals("te-IN") && s.codePoints().anyMatch(c -> c>=0x0B80 && c<=0x0BFF);
    }

    private void repaymentTurn(ClientSessionContext ctx,String answer,boolean voice) {
        var r=ctx.repayment;
        if (answer.equals("cancel") || java.time.Instant.now().isAfter(r.expiry())) {
            ctx.repayment=null;
            reply(ctx,"No payment recorded.",null,voice);
        } else if (answer.equals("confirm repayment") && r.method()!=null) {
            ctx.repayment=null;
            try { reply(ctx,draftsService.save(ctx.shopId,r),Map.of("kind","repayment_saved"),voice); }
            catch (IllegalArgumentException e) { reply(ctx,"Check the current Khata balance and start again.",null,voice); }
        } else {
            if (Set.of("cash","upi").contains(answer)) ctx.repayment=r.method(answer.toUpperCase(Locale.ROOT));
            reply(ctx,ctx.repayment.review(),Map.of("kind","repayment","ready",ctx.repayment.method()!=null),voice);
        }
    }

    private void setPrice(ClientSessionContext ctx,BigDecimal value) {
        var d=ctx.stock;
        if (value==null || value.signum()<=0 || value.scale()>2 || value.precision()>12) return;
        ctx.stock=new StockDraft(d.id(),d.shopId(),d.name(),d.unit(),d.quantity(),value,d.productId(),d.previousPrice(),d.expires());
        ctx.proposedPrice=null;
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
        if (answer.equals("cancel") || d.expires() < System.currentTimeMillis()) {
            ctx.stock = null;
            reply(ctx, "No stock added.", Map.of("kind", "cancelled"), voice);
        } else if (d.price()==null) {
            showStock(ctx,voice);
        } else if (d.price() != null && answer.equals("confirm")) {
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

    private static Tender tender(JsonNode plan,BigDecimal total,BigDecimal previous) {
        String method=plan.path("method").asText();
        boolean full=plan.path("full").asBoolean();
        BigDecimal paid=plan.has("amount")?ShopIntent.number(plan.get("amount")):
                method.equals("KHATA")?BigDecimal.ZERO:full?total:previous;
        if (paid==null) return null;
        if (paid.scale()>2 || paid.signum()<0 || paid.compareTo(total)>0 || (full && paid.compareTo(total)!=0)
                || method.equals("KHATA") && paid.signum()!=0 || !method.equals("KHATA") && paid.signum()==0)
            throw new IllegalArgumentException("Check the payment method and amount against the bill total.");
        if (plan.has("due") && ShopIntent.number(plan.get("due")).compareTo(total.subtract(paid))!=0)
            throw new IllegalArgumentException("The amount received and balance do not match this bill. How much was paid?");
        return method.isEmpty()?null:new Tender(method,paid);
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
        if ("hi-IN".equals(SarvamAIService.locale(language))) {
            String status=mode.equals("KHATA") ? "₹"+due+" उधार है।" :
                    (mode.equals("CASH")?"नकद":"UPI से")+" ₹"+amount+" मिले। "+
                    (received.compareTo(total)==0?"पूरा भुगतान हो गया।":"₹"+due+" बाकी हैं।");
            return status+" अभी सेव नहीं किया है। बिल सही है तो कन्फ़र्म करें।";
        }
        String status=mode.equals("KHATA") ? "I’ve put ₹"+due+" on Khata in the draft." :
                "Got it, ₹"+amount+(mode.equals("CASH")?" in cash.":" by UPI.")+
                (received.compareTo(total)==0?" That covers the bill.":" That leaves ₹"+due+" due.");
        return status+" If that looks right, say “confirm sale” to save it.";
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
        var origin=ctx.webSocketSession;
        Thread.startVirtualThread(() -> {
            try {
                // Never ask a second model to rewrite a reviewed amount or the draft status.
                if (!id.equals(ctx.activeDraftId) || ctx.webSocketSession!=origin) return;
                String audio = sarvam.synthesize(summary, language);
                if (id.equals(ctx.activeDraftId) && audio != null && !audio.isBlank()) {
                    sendMessage(origin, objectMapper.createObjectNode()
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
        // Khata has no tender. The review shows zero, while checkout requires an absent amount.
        if ("KHATA".equals(paymentMode) && amount!=null && amount.signum()==0) amount=null;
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
        if (targetDraftId==null || !targetDraftId.equals(ctx.activeDraftId)) {
            sendError(ctx.webSocketSession,"INVALID_ARGUMENTS","Review the current draft before cancelling.");
            return;
        }
        voiceBusinessTools.cancelSaleDraft(ctx.shopId, targetDraftId);
        ctx.saleCard=null;
        ctx.awaitingMethod=null; ctx.mode=null;
        ctx.paid=null;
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
        if(session instanceof TurnSocket tagged && payload instanceof ObjectNode obj)
            payload=obj.deepCopy().put("turn",tagged.turn);
        synchronized (session instanceof TurnSocket tagged ? tagged.getDelegate() : session) {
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
