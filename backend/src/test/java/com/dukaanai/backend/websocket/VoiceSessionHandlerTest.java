package com.dukaanai.backend.websocket;

import com.dukaanai.backend.dto.ProductDtos.ProductRequest;
import com.dukaanai.backend.entity.Shop;
import com.dukaanai.backend.entity.User;
import com.dukaanai.backend.repository.SaleRepository;
import com.dukaanai.backend.repository.ShopRepository;
import com.dukaanai.backend.repository.UserRepository;
import com.dukaanai.backend.security.JwtTokenProvider;
import com.dukaanai.backend.security.UserPrincipal;
import com.dukaanai.backend.service.impl.SarvamAIService;
import com.dukaanai.backend.service.impl.SarvamRealtime;
import com.dukaanai.backend.service.AiQueryService;
import com.dukaanai.backend.service.InventoryService;
import com.dukaanai.backend.service.VoiceBusinessTools;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.beans.factory.annotation.Autowired;
import com.dukaanai.backend.MongoIntegrationTest;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.socket.TextMessage;
import org.springframework.web.socket.WebSocketSession;

import java.math.BigDecimal;
import java.net.URI;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

@MongoIntegrationTest
@Transactional
class VoiceSessionHandlerTest {

    @Autowired
    private JwtTokenProvider jwtTokenProvider;

    @Autowired
    private VoiceBusinessTools voiceBusinessTools;

    private final SarvamAIService sarvam = mock(SarvamAIService.class);

    @Autowired
    private AiQueryService aiQueryService;

    @Autowired
    private SarvamToolRegistry sarvamToolRegistry;

    @Autowired
    private SarvamToolDispatcher sarvamToolDispatcher;

    @Autowired
    private ObjectMapper objectMapper;

    @Autowired
    private UserRepository userRepository;

    @Autowired
    private ShopRepository shopRepository;

    @Autowired
    private InventoryService inventoryService;

    @Autowired
    private SaleRepository saleRepository;

    private VoiceSessionHandler handler;
    private Shop shop;
    private User owner;

    @BeforeEach
    void setUp() {
        handler = new VoiceSessionHandler(
                jwtTokenProvider,
                voiceBusinessTools,
                sarvam,
                aiQueryService,
                sarvamToolRegistry,
                sarvamToolDispatcher,
                objectMapper
        );
        owner = userRepository.save(User.builder()
                .email("ws-owner-" + System.nanoTime() + "@dukaansaathi.test")
                .password("hashed")
                .fullName("Lakshmi Rao")
                .build());

        shop = shopRepository.save(Shop.builder()
                .name("Lakshmi Kirana")
                .ownerId(owner.getId())
                .build());

        inventoryService.createProduct(shop.getId(), ProductRequest.builder()
                .name("Rice")
                .category("Grains")
                .quantity(new BigDecimal("25.00"))
                .unit("kg")
                .price(new BigDecimal("170.00"))
                .minStock(new BigDecimal("5.00"))
                .build());
    }

    private WebSocketSession connect() throws Exception {
        var session = mock(WebSocketSession.class);
        when(session.getId()).thenReturn("test");
        when(session.isOpen()).thenReturn(true);
        String token = jwtTokenProvider.generateToken(UserPrincipal.create(owner, shop));
        when(session.getUri()).thenReturn(URI.create("ws://localhost/ws?token=" + token));
        when(sarvam.configured()).thenReturn(true);
        when(sarvam.normalizeCommand(anyString())).thenAnswer(call -> call.getArgument(0));
        handler.afterConnectionEstablished(session);
        return session;
    }

    private JsonNode tool(String name, String arguments) {
        var calls = objectMapper.createArrayNode();
        calls.addObject().put("id", "id").putObject("function").put("name", name).put("arguments", arguments);
        return calls;
    }

    @Test
    void audioRoundTripUsesShopInventoryAndSelectedLanguage() throws Exception {
        var session = connect();
        when(sarvam.transcribe(any(), eq("te"))).thenReturn("Rice stock?");
        when(sarvam.selectTool(anyString(), any())).thenReturn(tool("checkInventoryAndPrice", "{\"productName\":\"Rice\"}"));
        when(sarvam.synthesize(anyString(), eq("te"))).thenReturn("audio");
        String chunk = java.util.Base64.getEncoder().encodeToString(new byte[4096]);
        handler.handleTextMessage(session, new TextMessage("{\"type\":\"audio\",\"data\":\"" + chunk + "\"}"));
        verify(sarvam, never()).transcribe(any(), anyString());
        handler.handleTextMessage(session, new TextMessage("{\"type\":\"audio_end\",\"language\":\"te\"}"));
        var sent = ArgumentCaptor.forClass(TextMessage.class);
        verify(session, atLeast(4)).sendMessage(sent.capture());
        assertTrue(sent.getAllValues().stream().anyMatch(m -> m.getPayload().contains("availableStock")));
        assertTrue(sent.getAllValues().stream().anyMatch(m -> m.getPayload().contains("audio_out")));
    }

    private void say(WebSocketSession session, String text) throws Exception {
        handler.handleTextMessage(session, new TextMessage(objectMapper.createObjectNode()
                .put("type", "text_query").put("text", text).toString()));
    }

    private JsonNode lastEvent(WebSocketSession session, String type) throws Exception {
        var messages = ArgumentCaptor.forClass(TextMessage.class);
        verify(session, atLeastOnce()).sendMessage(messages.capture());
        for (var message : messages.getAllValues().reversed()) {
            var event = objectMapper.readTree(message.getPayload());
            if (type.equals(event.path("type").asText())) return event;
        }
        throw new AssertionError("Missing " + type);
    }

    @Test
    void partialSaleProducesReceiptAndUpdatesDailyAnalysis() throws Exception {
        var session = connect();
        when(sarvam.selectTool(anyString(), any())).thenReturn(tool("calculateSale", """
                {"items":[{"productName":"Rice","quantity":1,"unit":"kg"}],"customerName":"Suresh"}
                """));
        say(session, "Sold 1 kg rice to Suresh");
        assertTrue(lastEvent(session, "confirmation_card").path("spokenReply").asText().contains("partially"));
        say(session, "partially");
        say(session, "200 cash");
        say(session, "confirm sale");
        assertTrue(saleRepository.findByShopIdOrderByCreatedAtDesc(shop.getId()).isEmpty());
        say(session, "80 rupees");
        say(session, "cash");
        assertEquals(80, lastEvent(session, "reply").at("/data/paid").asInt());
        say(session, "confirm sale");
        var bill = lastEvent(session, "sale_finalized").at("/data/bill");
        assertEquals("Suresh", bill.path("customerName").asText());
        assertEquals("Rice", bill.at("/items/0/productName").asText());
        assertEquals("PARTIAL", bill.path("status").asText());
        assertEquals(90, bill.path("outstandingAmount").asInt());
        say(session, "List out overall today report");
        var report = lastEvent(session, "reply").path("data");
        assertEquals(170, report.path("total").asInt());
        assertEquals(80, report.path("received").asInt());
        assertEquals(90, report.path("due").asInt());
        assertEquals("Rice", report.at("/top/0/name").asText());
    }

    @Test
    void screenEditsReplaceSpokenPaymentBeforeVoiceConfirmation() throws Exception {
        var session = connect();
        when(sarvam.selectTool(anyString(), any())).thenReturn(tool("calculateSale", """
                {"items":[{"productName":"Rice","quantity":1,"unit":"kg"}],"customerName":"Dev"}
                """));
        say(session, "Sold 1 kg rice to Dev");
        say(session, "full cash");
        var edit = objectMapper.createObjectNode().put("type", "edit_payment").put("mode", "UPI")
                .put("draftId", lastEvent(session, "confirmation_card").at("/data/draftId").asText());
        handler.handleTextMessage(session, new TextMessage(edit.toString()));
        say(session, "confirm sale");
        assertTrue(saleRepository.findByShopIdOrderByCreatedAtDesc(shop.getId()).isEmpty());
        handler.handleTextMessage(session, new TextMessage(edit.put("amount", 60).toString()));
        say(session, "confirm sale");
        var bill = lastEvent(session, "sale_finalized").at("/data/bill");
        assertEquals(60, bill.path("receivedAmount").asInt());
        assertEquals("UPI", bill.path("paymentMode").asText());
        assertEquals(110, bill.path("outstandingAmount").asInt());
    }

    @Test
    void fullPaymentAsksForMethodAndRequiresConfirmation() throws Exception {
        var session = connect();
        when(sarvam.selectTool(anyString(), any())).thenReturn(tool("calculateSale", """
                {"items":[{"productName":"Rice","quantity":1,"unit":"kg"}],"customerName":"Dev"}
                """));
        say(session, "Sold 1 kg rice to Dev");
        say(session, "paid fully");
        assertTrue(lastEvent(session, "reply").path("spokenReply").asText().contains("cash or UPI"));
        say(session, "UPI");
        assertTrue(saleRepository.findByShopIdOrderByCreatedAtDesc(shop.getId()).isEmpty());
        say(session, "confirm sale");
        assertEquals("PAID", lastEvent(session, "sale_finalized").at("/data/bill/status").asText());
        assertEquals("UPI", lastEvent(session, "sale_finalized").at("/data/bill/paymentMode").asText());
    }

    @Test
    void restockAsksPriceAndPreservesProductSettings() throws Exception {
        var session = connect();
        when(sarvam.selectTool(anyString(), any())).thenReturn(tool("prepareStock", """
                {"name":"Rice","unit":"kg","quantity":10}
                """));
        say(session, "Add 10 kg rice to inventory");
        say(session, "180 rupees");
        var draft = lastEvent(session, "reply").at("/data/draft");
        assertEquals(180, draft.path("price").asInt());
        assertEquals(25, inventoryService.getProducts(shop.getId()).getFirst().getQuantity().intValue());
        say(session, "confirm stock");
        handler.handleTextMessage(session, new TextMessage(objectMapper.createObjectNode().put("type","stock_decision")
                .put("id",draft.path("id").asText()).put("confirm",true).toString()));
        var rice = inventoryService.getProducts(shop.getId()).getFirst();
        assertEquals(35, rice.getQuantity().intValueExact());
        assertEquals(180, rice.getPrice().intValueExact());
        assertEquals("Grains", rice.getCategory());
        assertEquals(5, rice.getMinStock().intValueExact());
    }

    @Test
    void cancelledNewStockAndWrongUnitNeverWrite() throws Exception {
        var session = connect();
        when(sarvam.selectTool(anyString(), any())).thenReturn(tool("prepareStock", """
                {"name":"Sugar","unit":"kg","quantity":10,"price":65}
                """));
        say(session, "Add sugar");
        say(session, "cancel");
        assertEquals(1, inventoryService.getProducts(shop.getId()).size());
        assertThrows(IllegalArgumentException.class, () -> voiceBusinessTools.prepareStock(shop.getId(),
                "Rice", "litre", BigDecimal.ONE, BigDecimal.TEN));
        say(session, "Add sugar");
        say(session, "confirm");
        assertEquals(2, inventoryService.getProducts(shop.getId()).size());
    }

    @Test
    void priceAndStockFollowUpsUseOnlyTheLastResolvedProduct() throws Exception {
        var session = connect();
        when(sarvam.selectTool(anyString(), any())).thenReturn(
                tool("checkInventoryAndPrice", "{\"productName\":\"Rice\"}"),
                tool("checkInventoryAndPrice", "{\"productName\":\"Saffron\"}"));
        say(session, "What is the price of rice?");
        say(session, "How much of it is left?");
        assertEquals(25, lastEvent(session, "reply").at("/data/stockQuantity").asInt());
        when(sarvam.transcribe(any(), eq("en"))).thenReturn("What is its price?");
        handler.handleTextMessage(session, microphoneChunk());
        handler.handleTextMessage(session, microphoneChunk());
        handler.handleTextMessage(session, new TextMessage("{\"type\":\"audio_end\"}"));
        assertEquals(170, lastEvent(session, "reply").at("/data/unitPrice").asInt());
        say(session, "Do I have saffron?");
        say(session, "What is its price?");
        assertTrue(lastEvent(session, "reply").path("spokenReply").asText().contains("Which product"));
        verify(sarvam, times(2)).selectTool(anyString(),any());
    }

    @Test
    void aggregateDebtUsesLiveCustomerBalancesAndNeverRoutesToSales() throws Exception {
        var session = connect();
        say(session, "What is the total outstanding balance in Khata?");
        assertEquals(0, lastEvent(session,"reply").at("/data/balance").intValue());
        assertTrue(lastEvent(session,"reply").path("spokenReply").asText().contains("Current Khata"));
        verify(sarvam, never()).selectTool(anyString(),any());
    }

    @Test
    void spokenCorrectionRepricesAndInvalidatesOldConfirmation() throws Exception {
        var session = connect();
        when(sarvam.selectTool(anyString(), any())).thenReturn(tool("calculateSale", """
                {"items":[{"productName":"Rice","quantity":1,"unit":"kg"}],"customerName":"Dev"}
                """));
        say(session,"Sold 1 kg rice to Dev");
        var before = lastEvent(session,"confirmation_card").at("/data/draftId").asText();
        say(session,"full cash");
        say(session,"change quantity to 2 kg");
        var changed = lastEvent(session,"confirmation_card").path("data");
        assertNotEquals(before, changed.path("draftId").asText());
        assertEquals(340,changed.path("totalAmount").asInt());
        say(session,"confirm sale");
        assertTrue(saleRepository.findByShopIdOrderByCreatedAtDesc(shop.getId()).isEmpty());
        say(session,"full cash");
        say(session,"confirm sale");
        assertEquals(340,lastEvent(session,"sale_finalized").at("/data/bill/receivedAmount").asInt());
    }

    private TextMessage microphoneChunk() {
        return new TextMessage(objectMapper.createObjectNode().put("type", "audio")
                .put("turn", 7).put("language", "en").put("data", new byte[2048]).toString());
    }

    @Test
    void partialIsDisplayOnlyAndOnlyTheFinalCanSelectATool() throws Exception {
        var session = connect();
        var live = mock(SarvamRealtime.class);
        when(sarvam.stream(eq("en"), any())).thenAnswer(call -> {
            call.<java.util.function.Consumer<String>>getArgument(1).accept("Sold rice");
            return live;
        });
        when(live.finish()).thenReturn("Rice stock?");
        when(sarvam.selectTool(eq("Rice stock?"), any())).thenReturn(
                tool("checkInventoryAndPrice", "{\"productName\":\"Rice\"}"));
        handler.handleTextMessage(session, microphoneChunk());
        handler.handleTextMessage(session, microphoneChunk());
        verify(live, times(2)).audio(any());
        verify(session).sendMessage(argThat(m -> m.getPayload().toString().contains("transcript_partial")));
        verify(sarvam, never()).selectTool(anyString(), any());
        handler.handleTextMessage(session, new TextMessage("{\"type\":\"audio_end\"}"));
        verify(sarvam).selectTool(eq("Rice stock?"), any());
        verify(sarvam, never()).transcribe(any(), anyString());
        verify(live).close();
        assertTrue(saleRepository.findByShopIdOrderByCreatedAtDesc(shop.getId()).isEmpty());
    }

    @Test
    void interruptionDiscardsAudioAndFailedStreamFallsBackOnce() throws Exception {
        var session = connect();
        var first = mock(SarvamRealtime.class);
        var second = mock(SarvamRealtime.class);
        when(sarvam.stream(eq("en"), any())).thenReturn(first, second);
        handler.handleTextMessage(session, microphoneChunk());
        handler.handleTextMessage(session, new TextMessage("{\"type\":\"interrupt\"}"));
        verify(first).close();
        verify(first, never()).finish();
        handler.handleTextMessage(session, microphoneChunk());
        handler.handleTextMessage(session, microphoneChunk());
        when(sarvam.transcribe(any(), anyString())).thenReturn("");
        handler.handleTextMessage(session, new TextMessage("{\"type\":\"audio_end\"}"));
        verify(second).finish();
        verify(sarvam).transcribe(argThat(bytes -> bytes.length == 4096), eq("en"));
        verify(sarvam, never()).selectTool(anyString(), any());
    }

    @Test
    void spokenSaleWithoutPaymentRequiresChoiceThenPersistsOnce() throws Exception {
        var session = connect();
        when(sarvam.transcribe(any(), eq("en"))).thenReturn("I sold 1 kg rice to Suresh");
        when(sarvam.selectTool(anyString(), any())).thenReturn(tool("calculateSale", """
                {"items":[{"productName":"Rice","quantity":1,"unit":"kg"}],"customerName":"Suresh"}
                """));
        var audio = objectMapper.createObjectNode().put("type", "audio").put("data", new byte[4096]);
        handler.handleTextMessage(session, new TextMessage(audio.toString()));
        handler.handleTextMessage(session, new TextMessage("{\"type\":\"audio_end\"}"));
        var sent = ArgumentCaptor.forClass(TextMessage.class);
        verify(session, atLeast(3)).sendMessage(sent.capture());
        var card = objectMapper.readTree(sent.getAllValues().stream()
                .map(TextMessage::getPayload).filter(p -> p.contains("confirmation_card")).findFirst().orElseThrow());
        assertEquals("PENDING", card.at("/data/paymentMode").asText());
        assertEquals(170, card.at("/data/totalAmount").asInt());
        var confirm = objectMapper.createObjectNode().put("type", "confirm_sale")
                .put("draftId", card.at("/data/draftId").asText());
        handler.handleTextMessage(session, new TextMessage(confirm.toString()));
        assertTrue(saleRepository.findByShopIdOrderByCreatedAtDesc(shop.getId()).isEmpty());
        confirm.put("paymentMode", "CASH");
        handler.handleTextMessage(session, new TextMessage(confirm.toString()));
        handler.handleTextMessage(session, new TextMessage(confirm.toString()));
        var sales = saleRepository.findByShopIdOrderByCreatedAtDesc(shop.getId());
        assertEquals(1, sales.size());
        assertEquals("Suresh", sales.getFirst().getCustomerName());
        assertEquals("PAID", sales.getFirst().getStatus());
        assertEquals(24, inventoryService.assistantMatches(shop.getId(), "Rice").getFirst().getQuantity().intValueExact());
    }

    @Test
    void onlyCurrentDraftCanBeConfirmedOnce() throws Exception {
        var session = connect();
        var saleCalls = (com.fasterxml.jackson.databind.node.ArrayNode) tool("calculateSale", """
                {"items":[{"productName":"Rice","quantity":2,"unit":"kg"}],"customerName":"Ramesh","paymentMode":"KHATA"}
                """);
        saleCalls.insert(0, tool("checkInventoryAndPrice", "{\"productName\":\"Rice\"}").get(0));
        when(sarvam.selectTool(anyString(), any())).thenReturn(saleCalls);
        handler.handleTextMessage(session, new TextMessage("{\"type\":\"text_query\",\"text\":\"Sold rice\"}"));
        var sent = ArgumentCaptor.forClass(TextMessage.class);
        verify(session, atLeast(3)).sendMessage(sent.capture());
        var card = objectMapper.readTree(sent.getAllValues().getLast().getPayload());
        assertEquals("confirmation_card", card.path("type").asText());
        assertEquals(340, card.at("/data/totalAmount").asInt());
        handler.handleTextMessage(session, new TextMessage("{\"type\":\"confirm_sale\",\"draftId\":\"wrong\"}"));
        assertTrue(saleRepository.findByShopIdOrderByCreatedAtDesc(shop.getId()).isEmpty());
        var confirm = new TextMessage("{\"type\":\"confirm_sale\",\"draftId\":\"" + card.at("/data/draftId").asText() + "\"}");
        handler.handleTextMessage(session, confirm);
        handler.handleTextMessage(session, confirm);
        assertEquals(1, saleRepository.findByShopIdOrderByCreatedAtDesc(shop.getId()).size());
    }

    @Test
    void offlineTextQueryUsesAuthoritativeInventoryWithoutHardcodedItems() throws Exception {
        String token = jwtTokenProvider.generateToken(UserPrincipal.create(owner, shop));
        WebSocketSession feSession = mock(WebSocketSession.class);
        when(feSession.getId()).thenReturn("fe-offline-1");
        when(feSession.getUri()).thenReturn(URI.create("ws://localhost:8080/ws/voice-assistant?token=" + token));
        when(feSession.isOpen()).thenReturn(true);

        handler.afterConnectionEstablished(feSession);
        handler.handleTextMessage(feSession, new TextMessage("{\"type\":\"text_query\",\"text\":\"How much sugar is left?\",\"language\":\"en\"}"));

        ArgumentCaptor<TextMessage> captor = ArgumentCaptor.forClass(TextMessage.class);
        verify(feSession, atLeast(3)).sendMessage(captor.capture());
        boolean mentionsSugarNotAvailable = captor.getAllValues().stream()
                .map(TextMessage::getPayload)
                .anyMatch(p -> p.contains("\"type\":\"reply\"") && p.toLowerCase().contains("sugar")
                        && p.toLowerCase().contains("not currently available"));
        assertTrue(mentionsSugarNotAvailable, "Should report Sugar missing instead of hardcoded Rice");
    }
}
