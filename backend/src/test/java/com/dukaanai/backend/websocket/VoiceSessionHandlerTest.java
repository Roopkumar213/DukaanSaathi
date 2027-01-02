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
import com.dukaanai.backend.service.ShopIntent;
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

    @Autowired private com.dukaanai.backend.service.ShopQuestions questions;
    @Autowired private com.dukaanai.backend.service.ShopDrafts drafts;
    @Autowired private com.dukaanai.backend.service.ConversationHistory history;
    @Autowired private com.dukaanai.backend.service.PurchasePlanner planner;
    @Autowired private com.dukaanai.backend.service.DailyClose closing;
    @Autowired private com.dukaanai.backend.service.CorrectionNames correctionNames;
    private VoiceSessionHandler handler;
    @Autowired private ShopIntent tools;
    private ShopIntent intents;
    private Shop shop;
    private User owner;

    @BeforeEach
    void setUp() {
        intents = spy(tools);
        doReturn(java.util.List.of()).when(intents).speechTerms(anyString(),anyString());
        // Legacy regression tests simulate an unavailable planner, never a live provider.
        doReturn(null).when(intents).plan(anyString(), anyString(), anyString(), any(ShopIntent.Snapshot.class), anyString(),any());
        handler = new VoiceSessionHandler(
                jwtTokenProvider,
                voiceBusinessTools,
                sarvam,
                objectMapper, drafts, planner, closing, correctionNames, history, intents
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

    // Ordered model outputs only. Never infer an intent from test input in the backend.
    private void responses(String jsonLines) {
        var queue = new java.util.ArrayDeque<>(jsonLines.strip().lines().toList());
        doAnswer(a -> {
            var response = objectMapper.createObjectNode().put("finish_reason","stop");
            response.putObject("message").put("content",queue.removeFirst());
            return response;
        }).when(sarvam).streamShop(any(),any(),any());
        var real=new ShopIntent(products,customers,saleRepository,objectMapper,sarvam);
        org.springframework.test.util.ReflectionTestUtils.setField(real,"records",questions);
        doAnswer(a->real.plan(a.getArgument(0),a.getArgument(1),a.getArgument(2),
                a.getArgument(3),a.getArgument(4),a.getArgument(5))).when(intents).plan(anyString(),anyString(),anyString(),any(),anyString(),any());
    }

    @Test
    void audioRoundTripUsesShopInventoryAndSelectedLanguage() throws Exception {
        responses("""
            {"op":"lookup","items":[{"name":"Rice"}]}
            """);
        var session = connect();
        when(sarvam.transcribe(any(), eq("te"))).thenReturn("Rice stock?");
        when(sarvam.synthesize(anyString(), eq("te"))).thenReturn("audio");
        String chunk = java.util.Base64.getEncoder().encodeToString(new byte[4096]);
        handler.handleTextMessage(session, new TextMessage("{\"type\":\"audio\",\"data\":\"" + chunk + "\"}"));
        verify(sarvam, never()).transcribe(any(), anyString());
        handler.handleTextMessage(session, new TextMessage("{\"type\":\"audio_end\",\"language\":\"te\"}"));
        var sent = ArgumentCaptor.forClass(TextMessage.class);
        verify(session, atLeast(4)).sendMessage(sent.capture());
        assertTrue(sent.getAllValues().stream().anyMatch(m -> m.getPayload().contains("25 kg")));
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
        responses("""
            {"op":"sale","items":[{"name":"Rice","qty":1,"unit":"kg"}],"customer":"Suresh"}
            {"op":"payment"}
            {"op":"payment","amount":200,"method":"CASH"}
            {"op":"confirm"}
            {"op":"payment","amount":80}
            {"op":"payment","method":"CASH"}
            {"op":"confirm"}
            {"op":"report","daysAgo":0}
            """);
        var session = connect();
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
        responses("""
            {"op":"sale","items":[{"name":"Rice","qty":1,"unit":"kg"}],"customer":"Dev"}
            {"op":"payment","method":"CASH","full":true}
            {"op":"confirm"}
            {"op":"confirm"}
            """);
        var session = connect();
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
        responses("""
            {"op":"sale","items":[{"name":"Rice","qty":1,"unit":"kg"}],"customer":"Dev"}
            {"op":"payment","full":true}
            {"op":"payment","method":"UPI"}
            {"op":"confirm"}
            """);
        var session = connect();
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
        responses("""
            {"op":"restock","items":[{"name":"Rice","qty":10,"unit":"kg"}]}
            {"op":"stockPrice","price":180}
            {"op":"confirm"}
            """);
        var session = connect();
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
        responses("""
            {"op":"restock","items":[{"name":"Sugar","qty":10,"unit":"kg"}]}
            {"op":"cancel"}
            {"op":"restock","items":[{"name":"Sugar","qty":10,"unit":"kg"}]}
            {"op":"confirm"}
            {"op":"stockPrice","price":65}
            {"op":"confirm"}
            """);
        var session = connect();
        say(session, "Add 10 kg sugar");
        say(session, "cancel");
        assertEquals(1, inventoryService.getProducts(shop.getId()).size());
        assertThrows(IllegalArgumentException.class, () -> voiceBusinessTools.prepareStock(shop.getId(),
                "Rice", "litre", BigDecimal.ONE, BigDecimal.TEN));
        say(session, "Add 10 kg sugar");
        say(session, "confirm stock");
        assertEquals(1, inventoryService.getProducts(shop.getId()).size(), "A model-supplied price needs review");
        say(session, "65 rupees");
        say(session, "confirm stock");
        assertEquals(2, inventoryService.getProducts(shop.getId()).size());
    }

    @Test
    void priceAndStockFollowUpsUseOnlyTheLastResolvedProduct() throws Exception {
        responses("""
            {"op":"lookup","items":[{"name":"Rice"}]}
            {"op":"lookup","items":[{"name":"@last"}]}
            {"op":"lookup","items":[{"name":"@last"}]}
            {"op":"lookup","items":[{"name":"Saffron"}]}
            {"op":"clarify","answer":"Which product do you mean?"}
            """);
        var session = connect();
        say(session, "What is the price of rice?");
        say(session, "How much of it is left?");
        assertTrue(lastEvent(session,"reply").path("spokenReply").asText().contains("25 kg"));
        when(sarvam.transcribe(any(), eq("en"))).thenReturn("What is its price?");
        handler.handleTextMessage(session, microphoneChunk());
        handler.handleTextMessage(session, microphoneChunk());
        handler.handleTextMessage(session, new TextMessage("{\"type\":\"audio_end\"}"));
        assertTrue(lastEvent(session,"reply").path("spokenReply").asText().contains("170"));
        say(session, "Do I have saffron?");
        say(session, "What is its price?");
        assertTrue(lastEvent(session, "reply").path("spokenReply").asText().contains("Which product"));
        verify(sarvam,times(5)).streamShop(any(),any(),any());
    }

    @Test
    void aggregateDebtUsesLiveCustomerBalancesAndNeverRoutesToSales() throws Exception {
        responses("""
            {"op":"debtors"}
            """);
        var session = connect();
        say(session, "What is the total outstanding balance in Khata?");
        assertTrue(lastEvent(session,"reply").path("spokenReply").asText().contains("₹0"));
        assertTrue(lastEvent(session,"reply").path("spokenReply").asText().contains("Total outstanding"));
        verify(sarvam, never()).selectTool(anyString(),any());
    }

    @Test
    void spokenCorrectionRepricesAndInvalidatesOldConfirmation() throws Exception {
        responses("""
            {"op":"sale","items":[{"name":"Rice","qty":1,"unit":"kg"}],"customer":"Dev"}
            {"op":"payment","method":"CASH","full":true}
            {"op":"correct","items":[{"name":"Rice","qty":2,"unit":"kg"}]}
            {"op":"confirm"}
            {"op":"payment","method":"CASH","full":true}
            {"op":"confirm"}
            """);
        var session = connect();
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

    @Test void multiLineCorrectionPreservesOilAndRequiresFreshConfirmation() throws Exception {
        responses("""
            {"op":"sale","items":[{"name":"Rice","qty":10,"unit":"kg"},{"name":"Oil","qty":1,"unit":"L"}],"customer":"Dev"}
            {"op":"payment","method":"CASH","full":true}
            {"op":"clarify","answer":"Which item should I change?"}
            {"op":"correct","items":[{"name":"Rice","qty":40,"unit":"kg"}]}
            {"op":"correct","items":[{"name":"Rice","qty":2,"unit":"kg"}]}
            {"op":"correct","items":[{"name":"Rice","qty":3,"unit":"kg"}]}
            {"op":"confirm"}
            """);
        inventoryService.createProduct(shop.getId(), ProductRequest.builder().name("Oil").category("Oil")
                .quantity(BigDecimal.TEN).minStock(BigDecimal.ONE).price(BigDecimal.valueOf(150)).unit("L").build());
        var s = connect();
        say(s,"Sold 10 kg rice and 1 L oil to Dev");
        var before = lastEvent(s,"confirmation_card").at("/data/draftId").asText();
        say(s,"full cash");
        assertTrue(ask(s,"make it two").contains("Which item"));
        assertTrue(ask(s,"change rice to 40 kg").contains("unchanged"));
        assertEquals(before,lastEvent(s,"confirmation_card").at("/data/draftId").asText());
        say(s,"No, two kilos of rice. Keep the oil.");
        var bill = lastEvent(s,"confirmation_card").path("data");
        assertNotEquals(before,bill.path("draftId").asText());
        assertEquals(490,bill.path("totalAmount").asInt());
        correctionNames.approve(shop.getId(),bill.at("/items/0/productId").asText(),"daily grain");
        assertTrue(correctionNames.names("other").isEmpty());
        say(s,"change daily grain to 3 kg");
        var latest=lastEvent(s,"confirmation_card").path("data");
        assertEquals(660,latest.path("totalAmount").asInt());
        handler.handleTextMessage(s,new TextMessage(objectMapper.createObjectNode().put("type","edit_line")
                .put("index",1).put("draftId",latest.path("draftId").asText()).put("quantity","2").toString()));
        assertEquals(810,lastEvent(s,"confirmation_card").at("/data/totalAmount").asInt());
        handler.handleTextMessage(s,new TextMessage(objectMapper.createObjectNode().put("type","edit_line")
                .put("index",1).put("draftId",latest.path("draftId").asText()).put("quantity","4").toString()));
        assertTrue(lastEvent(s,"reply").path("spokenReply").asText().contains("changed"));
        assertEquals(1,bill.at("/items/1/quantity").asInt());
        assertEquals("PENDING",bill.path("paymentMode").asText());
        say(s,"confirm sale");
        assertTrue(saleRepository.findByShopIdOrderByCreatedAtDesc(shop.getId()).isEmpty());
    }

    @Test void buyingDetailsPersistAndClosingUsesAuthenticatedShop() throws Exception {
        var mvc=org.springframework.test.web.servlet.setup.MockMvcBuilders.webAppContextSetup(web)
                .addFilters(security).build();
        var auth="Bearer "+jwtTokenProvider.generateToken(UserPrincipal.create(owner,shop));
        var rice=inventoryService.getProducts(shop.getId()).getFirst();
        var details=java.util.Map.of("productId",rice.getId(),"unit","kg","cost",250,"pack",5,"lead",2,"shelf",0,"supplier","Mill");
        var response=mvc.perform(org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put("/api/decisions/supply")
                .header("Authorization",auth).contentType("application/json").content(objectMapper.writeValueAsBytes(details)))
                .andReturn().getResponse();
        assertEquals(204,response.getStatus(),response.getContentAsString());
        var plan=mvc.perform(org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post("/api/decisions/plan")
                .header("Authorization",auth).contentType("application/json").content("{\"budget\":500,\"days\":7,\"incoming\":{}}"))
                .andReturn().getResponse();
        assertEquals(200,plan.getStatus(),plan.getContentAsString());
        assertEquals(250,objectMapper.readTree(plan.getContentAsString()).at("/lines/0/supply/cost").asInt());
        assertTrue(planner.plan("other",BigDecimal.TEN,7,java.util.Map.of()).lines().isEmpty());
        var close=mvc.perform(org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get("/api/decisions/close")
                .header("Authorization",auth)).andReturn().getResponse();
        assertEquals(200,close.getStatus());
        assertEquals(0,objectMapper.readTree(close.getContentAsString()).path("cashSales").asInt(-1));
    }

    @Autowired private com.dukaanai.backend.repository.ProductRepository products;

    @Test void forecastUsesCompletedIndianDaysAndDoesNotMutateInventory() {
        var rice=products.findByShopIdOrderByNameAsc(shop.getId()).getFirst();
        rice.setCreatedAt(java.time.LocalDateTime.now().minusDays(40));
        rice.setQuantity(BigDecimal.valueOf(3));
        rice.setMinStock(BigDecimal.ONE);
        products.save(rice);
        planner.save(shop.getId(),new com.dukaanai.backend.service.PurchasePlanner.Supply(
                rice.getId(),"kg",BigDecimal.valueOf(250),BigDecimal.valueOf(5),2,0,"Mill"));
        for (int days : new int[]{0,1,12,35}) {
            var sale=com.dukaanai.backend.entity.Sale.builder().shopId(shop.getId())
                    .createdAt(java.time.LocalDateTime.now().minusDays(days)).build();
            sale.addItem(com.dukaanai.backend.entity.SaleItem.builder().productId(rice.getId()).unit("kg")
                    .quantity(BigDecimal.valueOf(days==1 ? 14 : 42)).build());
            saleRepository.insert(sale);
        }
        var normal=planner.plan(shop.getId(),BigDecimal.valueOf(500),2,java.util.Map.of());
        assertEquals(2,normal.lines().getFirst().pace().intValueExact());
        assertEquals(2,normal.lines().getFirst().buy());
        var festive=planner.plan(shop.getId(),BigDecimal.valueOf(500),2,java.util.Map.of(),50);
        assertEquals(3,festive.lines().getFirst().pace().intValueExact());
        assertEquals(3,products.findById(rice.getId()).orElseThrow().getQuantity().intValueExact());
    }

    @Test void plansAndClosingAreReadOnly() throws Exception {
        responses("""
            {"op":"purchase","amount":500}
            {"op":"closing"}
            """);
        var session=connect();
        ask(session,"I have 500 rupees. What should I buy?");
        assertEquals(500,lastEvent(session,"reply").at("/data/budget").asInt());
        ask(session,"Close the day");
        assertEquals("closing",lastEvent(session,"reply").at("/data/kind").asText());
        assertTrue(saleRepository.findByShopIdOrderByCreatedAtDesc(shop.getId()).isEmpty());
    }

    private TextMessage microphoneChunk() {
        return new TextMessage(objectMapper.createObjectNode().put("type", "audio")
                .put("turn", 7).put("language", "en").put("data", new byte[2048]).toString());
    }

    @Test
    void partialIsDisplayOnlyAndOnlyTheFinalCanSelectATool() throws Exception {
        responses("""
            {"op":"lookup","items":[{"name":"Rice"}]}
            """);
        var session = connect();
        var live = mock(SarvamRealtime.class);
        when(sarvam.stream(eq("en"), any())).thenAnswer(call -> {
            call.<java.util.function.Consumer<String>>getArgument(1).accept("Sold rice");
            return live;
        });
        when(live.finish()).thenReturn("Rice stock?");
        handler.handleTextMessage(session, microphoneChunk());
        handler.handleTextMessage(session, microphoneChunk());
        verify(live, times(2)).audio(any());
        verify(session).sendMessage(argThat(m -> m.getPayload().toString().contains("transcript_partial")));
        verify(sarvam, never()).selectTool(anyString(), any());
        handler.handleTextMessage(session, new TextMessage("{\"type\":\"audio_end\"}"));
        verify(sarvam).streamShop(any(),any(),any());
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
        responses("""
            {"op":"sale","items":[{"name":"Rice","qty":1,"unit":"kg"}],"customer":"Suresh"}
            """);
        var session = connect();
        when(sarvam.transcribe(any(), eq("en"))).thenReturn("I sold 1 kg rice to Suresh");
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
        responses("""
            {"op":"sale","items":[{"name":"Rice","qty":2,"unit":"kg"}],"customer":"Ramesh","method":"KHATA"}
            """);
        var session = connect();
        handler.handleTextMessage(session, new TextMessage("{\"type\":\"text_query\",\"text\":\"Sold 2 kg rice to Ramesh on Khata\"}"));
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
        responses("""
            {"op":"lookup","items":[{"name":"Sugar"}]}
            """);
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
                        && p.toLowerCase().contains("not in inventory"));
        assertTrue(mentionsSugarNotAvailable, "Should report Sugar missing instead of hardcoded Rice");
    }

    @Autowired private com.dukaanai.backend.repository.CustomerRepository customers;
    @Autowired private com.dukaanai.backend.repository.PaymentRepository payments;

    private com.dukaanai.backend.entity.Customer debtor(String name,int balance) {
        return customers.save(com.dukaanai.backend.entity.Customer.builder().shopId(shop.getId())
                .name(name).balance(BigDecimal.valueOf(balance)).build());
    }

    private String ask(WebSocketSession session,String text) throws Exception {
        say(session,text);
        return lastEvent(session,"reply").path("spokenReply").asText();
    }

    @Test
    void interruptionReadsLedgerAndPreservesUnconfirmedBill() throws Exception {
        debtor("Meena",321);
        var s=connect();
        doReturn(objectMapper.readTree("""
                {"op":"sale","customer":"Meena","items":[{"name":"Rice","qty":3,"unit":"kg"}]}
                """),objectMapper.readTree("""
                {"op":"dues","customer":"Meena"}
                """),objectMapper.readTree("""
                {"op":"correct","items":[{"name":"Rice","qty":2,"unit":"kg"}]}
                """),objectMapper.readTree("""
                {"op":"cancel"}
                """)).when(intents).plan(eq(shop.getId()),anyString(),anyString(),any(ShopIntent.Snapshot.class),anyString(),any());
        say(s,"Meena took three kilos of rice");
        assertEquals(510,lastEvent(s,"confirmation_card").at("/data/totalAmount").asInt());
        assertTrue(ask(s,"What did she already owe?").contains("321"));
        verify(intents).plan(eq(shop.getId()),eq("What did she already owe?"),anyString(),
                argThat(memory -> memory.history().size()==1 && memory.history().getFirst().getFirst().contains("Meena") && "Meena".equals(memory.subjects().get("customer"))),contains("Meena"),any());
        say(s,"Actually two kilos");
        assertEquals(340,lastEvent(s,"confirmation_card").at("/data/totalAmount").asInt());
        say(s,"Forget the bill");
        assertEquals("sale_cancelled",lastEvent(s,"sale_cancelled").path("type").asText());
        assertTrue(saleRepository.findByShopIdOrderByCreatedAtDesc(shop.getId()).isEmpty());
    }

    @Test
    void newSugarWaitsForConfirmationAndSavesOnce() throws Exception {
        var s=connect();
        doReturn(objectMapper.readTree("""
                {"op":"restock","items":[{"name":"Sugar","qty":10,"unit":"kg"}],"selling":true,"price":100}
                """)).when(intents).plan(anyString(),anyString(),anyString(),any(ShopIntent.Snapshot.class),anyString(),any());
        String question="Can we add a 10 kg sugar to the inventory with a selling price of ₹100 per kg?";
        assertTrue(ask(s,question).contains("Create a new product"));
        var draft=lastEvent(s,"reply").at("/data/draft");
        assertEquals(100,draft.path("price").asInt());
        assertEquals(1,inventoryService.getProducts(shop.getId()).size());
        var confirm=new TextMessage(objectMapper.createObjectNode().put("type","stock_decision")
                .put("id",draft.path("id").asText()).put("confirm",true).toString());
        handler.handleTextMessage(s,confirm);
        handler.handleTextMessage(s,confirm);
        var products=inventoryService.getProducts(shop.getId());
        assertEquals(2,products.size());
        var sugar=products.stream().filter(x->x.getName().equalsIgnoreCase("Sugar")).findFirst().orElseThrow();
        assertEquals(10,sugar.getQuantity().intValueExact());
        assertEquals("kg",sugar.getUnit());
        assertEquals(100,sugar.getPrice().intValueExact());
    }

    @Test
    void inventedStockNameCannotCreateADraft() throws Exception {
        var s=connect();
        doReturn(objectMapper.readTree("""
                {"op":"restock","items":[{"name":"Coffee","qty":4,"unit":"kg"}],"price":77}
                """)).when(intents).plan(anyString(),anyString(),anyString(),any(ShopIntent.Snapshot.class),anyString(),any());
        assertTrue(ask(s,"Put four kilos into stock").contains("Which product"));
        assertTrue(lastEvent(s,"reply").at("/data/draft").isMissingNode());
        assertEquals(1,inventoryService.getProducts(shop.getId()).size());
    }

    @Test
    void decimalUnitsAndChangeComeFromShopPrices() throws Exception {
        var p=objectMapper.readTree("""
                {"op":"change","amount":200,"items":[{"name":"Rice","qty":750,"unit":"g","price":1}]}
                """);
        assertEquals("Total ₹127.5, change ₹72.5",tools.read(shop.getId(),p));
        assertThrows(IllegalArgumentException.class,()->tools.read("other-shop",p));
        assertThrows(IllegalArgumentException.class,()->ShopIntent.quantity(p.at("/items/0"),"litre"));
        assertThrows(IllegalArgumentException.class,()->ShopIntent.quantity(objectMapper.readTree("{\"qty\":-2}"),"kg"));
        assertNull(tools.read(shop.getId(),objectMapper.readTree("{\"op\":\"finalizeSale\"}")));
    }

    @Test
    void memoryIsBoundedAndIndependentOfOtherConnections() {
        var a=new ShopIntent.Memory();
        var b=new ShopIntent.Memory();
        for(int i=0;i<12;i++)a.remember("q"+i,"a"+i);
        assertEquals(8,a.recent().size());
        assertEquals("q4",a.recent().getFirst().getFirst());
        assertTrue(b.recent().isEmpty());
        a.clear();
        assertTrue(a.recent().isEmpty());
    }

    @Test
    void adviceHistoryFollowsTheSocketAndCanBeCleared() throws Exception {
        responses("""
            {"op":"advice","answer":"Try small bundles"}
            {"op":"advice","answer":"Pair rice and dal"}
            {"op":"clearMemory"}
            {"op":"advice","answer":"New plan"}
            """);
        var s=connect();
        assertEquals("Try small bundles",ask(s,"How can I attract customers?"));
        assertEquals("Pair rice and dal",ask(s,"Give me an example"));
        verify(sarvam).streamShop(argThat(m->m.at("/1/content").asText().contains("Try small bundles")),any(),any());
        assertEquals("Conversation cleared.",ask(s,"clear memory"));
        assertEquals("New plan",ask(s,"Help me plan a display"));
        verify(sarvam).streamShop(argThat(m->m.at("/1/content").asText().contains("Help me plan") && !m.at("/1/content").asText().contains("Try small bundles")),any(),any());
        verify(sarvam,never()).selectTool(anyString(),any());
    }

    @Test
    void outstandingIsNotReceiptsAndPercentUsesLastCustomer() throws Exception {
        responses("""
            {"op":"debtors"}
            {"op":"debtors"}
            {"op":"debtors"}
            {"op":"debtors"}
            {"op":"highest"}
            {"op":"share","customer":"Suresh"}
            {"op":"share","a":190,"b":200}
            """);
        var s=connect();
        debtor("Suresh",190);
        debtor("Ramu",10);
        payments.save(com.dukaanai.backend.entity.Payment.builder().shopId(shop.getId()).amount(BigDecimal.valueOf(400)).build());
        for (var q:List.of("Who has pending payments?", "Spending payments","Who has pendng paymnts?", "Who has pendign payments?")) {
            var a=ask(s,q);
            assertTrue(a.contains("Suresh") && a.contains("Ramu") && a.contains("200") && !a.contains("400"),a);
        }
        assertTrue(ask(s,"Who has the highest outstanding balance?").contains("190"));
        assertTrue(ask(s,"What percentage of the total outstanding is that?").contains("95%"));
        assertTrue(ask(s,"190 is what percent of 200?").contains("95%"));
        verify(sarvam,never()).selectTool(anyString(),any());
    }

    @Test
    void repaymentIsOnlyWrittenAfterExplicitConfirmation() throws Exception {
        responses("""
            {"op":"repay","customer":"ETU test customer 2312","amount":10,"method":"CASH"}
            {"op":"repay","customer":"E2E TEST CUSTOMER 2312","amount":10,"method":"CASH"}
            {"op":"cancel"}
            {"op":"repay","customer":"E2E TEST CUSTOMER 2312","amount":10,"method":"CASH"}
            {"op":"confirm"}
            """);
        var s=connect();
        var c=debtor("E2E TEST CUSTOMER 2312",10);
        assertTrue(ask(s,"ETU test customer 2312 paid 10 rupees cash today.").contains("exact"));
        assertTrue(ask(s,"E2E test customer 2312 paid ten rupees cash today.").contains("CASH"));
        ask(s,"cancel");
        assertTrue(payments.findByShopIdOrderByCreatedAtDesc(shop.getId()).isEmpty());
        String review=ask(s,"Record a 10 rupee cash payment from E2E TEST CUSTOMER 2312 today to clear their Khata balance");
        assertTrue(review.contains("Remaining Khata \u20b90"),review);
        assertEquals(10,customers.findById(c.getId()).orElseThrow().getBalance().intValue());
        ask(s,"confirm repayment");
        assertEquals(0,customers.findById(c.getId()).orElseThrow().getBalance().signum());
        assertEquals(1,payments.findByShopIdOrderByCreatedAtDesc(shop.getId()).size());
    }

    @Test
    void missingMethodRequiresClarification() throws Exception {
        responses("""
            {"op":"repay","customer":"Suresh","amount":50}
            {"op":"confirm"}
            {"op":"payment","method":"UPI"}
            {"op":"cancel"}
            {"op":"repay","customer":"Suresh","amount":50,"method":"UPI"}
            {"op":"cancel"}
            """);
        var s=connect();
        debtor("Suresh",190);
        assertTrue(ask(s,"Suresh paid 50 rupees towards his Khata").contains("cash or UPI"));
        ask(s,"confirm repayment");
        assertTrue(payments.findByShopIdOrderByCreatedAtDesc(shop.getId()).isEmpty());
        assertTrue(ask(s,"UPI").contains("140"));
        ask(s,"cancel");
        assertTrue(ask(s,"Suresh paid 50 rupees by UPI towards his Khata").contains("140"));
        ask(s,"cancel");
    }

    @Test
    void concreteAndContextualExamplesNeverWrite() throws Exception {
        responses("""
            {"op":"lookup","items":[{"name":"Rice"}]}
            {"op":"capacity","items":[{"name":"Rice","qty":2,"unit":"kg"}]}
            {"op":"subtract","a":13,"b":2}
            {"op":"subtract","a":10,"b":10,"currency":true}
            {"op":"threshold","items":[{"name":"Rice"}]}
            {"op":"quote","items":[{"name":"Rice","qty":1,"unit":"kg"}]}
            {"op":"navigate"}
            """);
        var s=connect();
        ask(s,"rice stock");
        assertTrue(ask(s,"If I sell 2 kg of it, how many kg would remain? This is hypothetical; do not change any records.").contains("23 kg"));
        assertTrue(ask(s,"If I start with 13 kg rice and sell 2 kg how much is left?").contains("11"));
        assertTrue(ask(s,"Ramu owed 10 yesterday and paid 10 today.").contains("\u20b90"));
        assertTrue(ask(s,"How many kilograms of rice can I sell before reaching minimum stock?").contains("20 kg"));
        assertTrue(ask(s,"1 kg price").contains("170"));
        assertTrue(saleRepository.findByShopIdOrderByCreatedAtDesc(shop.getId()).isEmpty());
        say(s,"Open inventory");
        assertEquals("inventory",lastEvent(s,"reply").at("/data/page").asText());
    }

    @Test
    void priceChangeIsNotAssumedAndMustBeSpoken() throws Exception {
        responses("""
            {"op":"restock","items":[{"name":"Rice","qty":500,"unit":"g"}],"price":180}
            {"op":"clarify","answer":"Is that cost or selling price?"}
            {"op":"stockPrice","selling":true}
            {"op":"cancel"}
            {"op":"restock","items":[{"name":"Rice","qty":500,"unit":"g"}],"keep":true}
            {"op":"cancel"}
            {"op":"restock","items":[{"name":"Rice","qty":10,"unit":"kg"}]}
            {"op":"stockPrice","keep":true}
            {"op":"cancel"}
            """);
        var s=connect();
        String a=ask(s,"Draft adding 500 grams of rice to stock at 180 rupees per kilogram. Do not save it");
        assertTrue(a.contains("cost or selling"),a);
        assertTrue(ask(s,"confirm").contains("cost or selling"));
        String b=ask(s,"selling price");
        assertTrue(b.contains("0.5 kg") && b.contains("170 to 180"),b);
        ask(s,"cancel");
        assertTrue(ask(s,"Add 500 grams of rice; keep the current selling price unchanged").contains("170"));
        ask(s,"cancel");
        ask(s,"Add 10 kg rice to inventory");
        assertTrue(ask(s,"Keep it at 170 rupees per kg.").contains("170"));
        ask(s,"cancel");
        assertEquals(25,inventoryService.getProducts(shop.getId()).getFirst().getQuantity().intValue());
    }

    @Test
    void explicitCashAndLitreAliasesProduceReviewOnly() throws Exception {
        responses("""
            {"op":"sale","items":[{"name":"Fortune Sunflower Oil","qty":1,"unit":"L"}],"customer":"","method":"CASH","full":true}
            {"op":"cancel"}
            {"op":"sale","items":[{"name":"Fortune Sunflower Oil","qty":1,"unit":"L"}],"customer":"","method":"CASH","full":true}
            {"op":"cancel"}
            {"op":"sale","items":[{"name":"Rice","qty":1,"unit":"kg"}],"customer":"Suresh","method":"CASH","amount":170}
            {"op":"cancel"}
            {"op":"sale","items":[{"name":"Rice","qty":1,"unit":"kg"}],"customer":"","method":"CASH","full":true}
            {"op":"cancel"}
            {"op":"lookup","items":[{"name":"Rice"},{"name":"Fortune Sunflower Oil"}]}
            """);
        var s=connect();
        inventoryService.createProduct(shop.getId(),ProductRequest.builder().name("Fortune Sunflower Oil")
                .category("Oil").quantity(BigDecimal.TEN).minStock(BigDecimal.ONE).unit("L").price(BigDecimal.valueOf(2)).build());
        for (String q:List.of("Draft a cash sale of one litre Fortune Sunflower Oil",
                "Craft a cash sale of 1 liter Fortune sunflower oil, do not say it.",
                "Sold 1 kg rice to Suresh for 170 rupees, received 170 cash.",
                "Draft only: Sold 1 kg rice, paid fully in cash. Do not save.")) {
            say(s,q);
            var data=lastEvent(s,"confirmation_card").path("data");
            assertEquals("CASH",data.path("selectedMode").asText());
            assertEquals(0,data.path("totalAmount").decimalValue().compareTo(data.path("selectedAmount").decimalValue()));
            say(s,"cancel");
        }
        assertTrue(saleRepository.findByShopIdOrderByCreatedAtDesc(shop.getId()).isEmpty());
        assertTrue(ask(s,"Stock of Rice and Fortune Sunflower Oil").contains("10 L"));
    }

    @Test
    void datedSalesReceiptsAndLastActivityAreDistinct() throws Exception {
        responses("""
            {"op":"transactions","date":"2026-12-23","source":"sales","customer":"Suresh","credit":true}
            {"op":"transactions","date":"2026-12-23","source":"payments","method":"UPI","customer":"Suresh"}
            {"op":"transactions","date":"2026-12-23","source":"sales"}
            {"op":"activity"}
            {"op":"report","daysAgo":1}
            """);
        var s=connect();
        var d=java.time.LocalDateTime.of(2026,12,23,12,0);
        for (int i=0;i<2;i++) saleRepository.save(com.dukaanai.backend.entity.Sale.builder().shopId(shop.getId())
                .customerName("Suresh").createdAt(d.plusHours(i)).totalAmount(BigDecimal.valueOf(190))
                .outstandingAmount(BigDecimal.valueOf(190)).build());
        payments.save(com.dukaanai.backend.entity.Payment.builder().shopId(shop.getId()).customerName("Suresh")
                .paymentMode("UPI").amount(BigDecimal.valueOf(200)).createdAt(d).build());
        payments.save(com.dukaanai.backend.entity.Payment.builder().shopId(shop.getId()).customerName("Other")
                .paymentMode("UPI").amount(BigDecimal.TEN).createdAt(d).build());
        assertTrue(ask(s,"How much did I sell to Suresh on credit on December 23, 2026, before repayments?").contains("380"));
        assertTrue(ask(s,"How much did Suresh pay by UPI on December 23, 2026?").contains("200"));
        assertTrue(ask(s,"How much did I sell on December 23, 2026?").contains("2 sales"));
        assertTrue(ask(s,"What is the most recent activity in my shop: a sale or a payment?").contains("sale to Suresh"));
        var yesterday=java.time.LocalDate.now(com.dukaanai.backend.service.ShopQuestions.INDIA).minusDays(1);
        assertTrue(ask(s,"What were the total sales yesterday?").contains(yesterday.toString()));
    }

    @Test void inventoryListsReadActualQuantitiesAndRequestedMinimums() throws Exception {
        responses("""
            {"op":"current"}
            {"op":"minimums"}
            """);
        var session = connect();
        inventoryService.createProduct(shop.getId(), ProductRequest.builder().name("Sunflower Oil")
                .category("Oil").quantity(new BigDecimal("2.50")).minStock(BigDecimal.ONE)
                .unit("L").price(BigDecimal.TEN).build());
        inventoryService.createProduct(shop.getId(), ProductRequest.builder().name("Salt")
                .category("Groceries").quantity(BigDecimal.ZERO).minStock(BigDecimal.TEN)
                .unit("kg").price(BigDecimal.TEN).build());
        String list = ask(session, "List the products in inventory and their quantities.");
        assertEquals("Rice: 25 kg.\nSalt: 0 kg.\nSunflower Oil: 2.5 L.", list);
        var stream = mock(SarvamRealtime.class);
        when(sarvam.stream(eq("en"), any())).thenReturn(stream);
        when(stream.finish()).thenReturn("List out those products and the minimum stock");
        when(sarvam.synthesize(anyString(), anyString())).thenReturn("audio");
        handler.handleTextMessage(session, microphoneChunk());
        handler.handleTextMessage(session, microphoneChunk());
        handler.handleTextMessage(session, new TextMessage("{\"type\":\"audio_end\"}"));
        String minimums = lastEvent(session, "reply").path("spokenReply").asText();
        verify(sarvam).synthesize(eq(minimums), anyString());
        var saved = history.read(shop.getId(), owner.getId(), null, null).turns();
        assertEquals(2, saved.size());
        assertTrue(saved.getFirst().voice());
        assertEquals(minimums, saved.getFirst().answer());
        assertEquals(list, saved.getLast().answer());
        assertEquals(saved.getFirst().id(), lastEvent(session, "reply").path("turnRecord").path("id").asText());
        assertEquals("Rice: 25 kg (minimum 5 kg).\nSalt: 0 kg (minimum 10 kg).\nSunflower Oil: 2.5 L (minimum 1 L).", minimums);
        assertEquals(minimums, voiceBusinessTools.searchProducts(shop.getId(), "").getMessage());
        assertEquals("Rice: 25 kg (minimum 5 kg).", voiceBusinessTools.searchProducts(shop.getId(), "Rice").getMessage());
        verify(sarvam, never()).selectTool(anyString(), any());
    }

    @Test void semanticInventoryTurnsUseFreshShopFactsAndRespectCorrections() throws Exception {
        responses("""
            {"op":"minimums"}
            {"op":"current"}
            {"op":"low"}
            """);
        var session = connect();
        assertTrue(ask(session, "Show the reorder point for each thing on my shelves").contains("minimum 5 kg"));
        assertEquals("Rice: 25 kg.", ask(session, "No, I meant how much of each I have left"));
        assertTrue(ask(session, "Which ones need replenishing?").contains("0 of 1"));
        assertTrue(saleRepository.findByShopIdOrderByCreatedAtDesc(shop.getId()).isEmpty());
    }

    @Autowired private org.springframework.web.context.WebApplicationContext web;
    @Autowired private org.springframework.security.web.FilterChainProxy security;

    @Test void historyIsAvailableThroughAuthenticatedHttp() throws Exception {
        var mvc = org.springframework.test.web.servlet.setup.MockMvcBuilders.webAppContextSetup(web)
                .addFilters(security).build();
        var token = jwtTokenProvider.generateToken(UserPrincipal.create(owner, shop));
        var turn = history.save(shop.getId(), owner.getId(), "Question", "Answer", true);
        for (String suffix : List.of("", "?date=" + turn.day())) {
            var result = mvc.perform(org.springframework.test.web.servlet.request.MockMvcRequestBuilders
                    .get("/api/ai/history" + suffix).header("Authorization", "Bearer " + token))
                    .andReturn().getResponse();
            assertEquals(200, result.getStatus(), result.getContentAsString());
            assertEquals(turn.id(),objectMapper.readTree(result.getContentAsString()).at("/turns/0/id").asText());
        }
    }

    @Test void socketHistoryUsesAuthenticatedOwnerAndIgnoresSuppliedIdentity() throws Exception {
        responses("""
            {"op":"list"}
            """);
        var session = connect();
        var saved = history.save(shop.getId(), owner.getId(), "Mine", "Answer", true);
        history.save("other","other","Private","Hidden",false);
        handler.handleTextMessage(session,new TextMessage("""
                {"type":"history_request","requestId":3,"shopId":"other","userId":"other","date":"%s"}
                """.formatted(saved.day())));
        var response = lastEvent(session,"history_page");
        assertEquals(3,response.path("requestId").asInt());
        assertEquals(1,response.at("/page/turns").size());
        assertEquals("Mine",response.at("/page/turns/0/question").asText());
        handler.handleTextMessage(session,new TextMessage("""
                {"type":"history_request","requestId":4,"before":"bad"}
                """));
        assertTrue(lastEvent(session,"history_page").path("unavailable").asBoolean());
        assertFalse(ask(session,"List inventory").isBlank());
    }

    @Test void dailyHistoryIsPrivateAndPaged() {
        for (int i=0;i<32;i++) history.save(shop.getId(),owner.getId(),"Q"+i,"A"+i,false);
        var page = history.read(shop.getId(), owner.getId(), null, null);
        assertEquals(30,page.turns().size());
        assertEquals("Q31",page.turns().getFirst().question());
        var date = java.time.LocalDate.parse(page.turns().getFirst().day());
        var older = history.read(shop.getId(),owner.getId(),date,page.next());
        assertEquals(2,older.turns().size());
        assertNull(older.next());
        assertTrue(history.read("other",owner.getId(),null,null).turns().isEmpty());
        assertTrue(history.read(shop.getId(),"other",null,null).turns().isEmpty());
        assertTrue(history.read(shop.getId(),owner.getId(),date.minusDays(1),null).turns().isEmpty());
        assertThrows(IllegalArgumentException.class, () -> history.read(shop.getId(),owner.getId(),null,"bad"));
    }

    @Test void explicitProductAndThresholdQuestionsUseInventory() throws Exception {
        responses("""
            {"op":"low"}
            {"op":"lookup","items":[{"name":"Fortune Sunflower Oil"}]}
            {"op":"low"}
            """);
        var s=connect();
        assertTrue(ask(s,"Are any products low on stock?").contains("0 of 1"));
        inventoryService.createProduct(shop.getId(),ProductRequest.builder().name("Fortune Sunflower Oil")
                .category("Oil").quantity(BigDecimal.TEN).minStock(BigDecimal.TEN).unit("L").price(BigDecimal.valueOf(2)).build());
        String oil=ask(s,"How much Fortune Sunflower Oil do I have in stock, and what is its price per litre?");
        assertTrue(oil.contains("10 L") && oil.contains("₹2/L"),oil);
        var low=ask(s,"Which items are low on stock according to their minimum levels?");
        assertTrue(low.contains("1 of 2") && low.contains("Fortune Sunflower Oil"),low);
        verify(sarvam,never()).selectTool(anyString(),any());
    }

    @Test void costAndCapacityAreReadOnly() throws Exception {
        responses("""
            {"op":"multiply","a":2,"b":3,"currency":true}
            {"op":"capacity","items":[{"name":"Rice","qty":1,"unit":"kg"}],"count":8}
            {"op":"capacity","items":[{"name":"Rice","qty":1,"unit":"kg"}],"count":26}
            """);
        var s=connect();
        assertTrue(ask(s,"If 1 litre costs 2 rupees, how much do 3 litres cost? This is hypothetical; do not save anything.").contains("\u20b96"));
        assertTrue(ask(s,"Can I fill eight 1 kg bags of rice with what I have left? This is only a question; do not record a sale or change anything.").startsWith("Yes,"));
        assertTrue(ask(s,"Can I fill 26 1 kg bags of rice?").contains("1 kg short"));
        verify(sarvam,never()).selectTool(anyString(),any());
        assertTrue(saleRepository.findByShopIdOrderByCreatedAtDesc(shop.getId()).isEmpty());
    }

    @Test void adviceContextAndNegatedLookupStayOutsideTools() throws Exception {
        responses("""
            {"op":"advice","answer":"Put popular items at eye level"}
            {"op":"advice","answer":"Easier to see"}
            {"op":"advice","answer":"Labels identify contents"}
            """);
        var s=connect();
        ask(s,"How should I arrange shelves?");
        assertEquals("Easier to see",ask(s,"Why put the popular items at eye level?"));
        verify(sarvam).streamShop(argThat(m->m.at("/1/content").asText().contains("Put popular items")),any(),any());
        assertEquals("Labels identify contents",ask(s,"Do not check my rice stock. Explain why bags of rice should have labels."));
        verify(sarvam,never()).selectTool(anyString(),any());
    }

    @Test void isolatedUnitIsNotSubmittedAsShopRequest() throws Exception {
        responses("""
            {"op":"clarify","answer":"How many kilos of what?"}
            """);
        var s=connect();
        when(sarvam.transcribe(any(),eq("en"))).thenReturn("Kilo");
        handler.handleTextMessage(s,new TextMessage(objectMapper.createObjectNode().put("type","audio").put("data",new byte[4096]).toString()));
        handler.handleTextMessage(s,new TextMessage("{\"type\":\"audio_end\"}"));
        assertEquals("How many kilos of what?",lastEvent(s,"reply").path("spokenReply").asText());
        assertTrue(saleRepository.findByShopIdOrderByCreatedAtDesc(shop.getId()).isEmpty());
        verify(sarvam,never()).selectTool(anyString(),any());
    }

    @Test void recoverTemporaryFailureBeforeRoutingOnlyOnce() throws Exception {
        responses("""
            {"op":"clarify","answer":"How many kilos of what?"}
            """);
        var s=connect();
        when(sarvam.transcribe(any(),eq("en")))
                .thenThrow(new org.springframework.web.client.ResourceAccessException("offline"))
                .thenReturn("Kilo");
        handler.handleTextMessage(s,new TextMessage(objectMapper.createObjectNode().put("type","audio").put("data",new byte[4096]).toString()));
        handler.handleTextMessage(s,new TextMessage("{\"type\":\"audio_end\"}"));
        verify(sarvam,times(2)).transcribe(any(),eq("en"));
        assertEquals("How many kilos of what?",lastEvent(s,"reply").path("spokenReply").asText());
        assertTrue(saleRepository.findByShopIdOrderByCreatedAtDesc(shop.getId()).isEmpty());
        verify(sarvam,never()).selectTool(anyString(),any());
    }

    @Test void fallbackCannotApplySaleOrConfirmation() throws Exception {
        var s=connect();
        when(sarvam.transcribe(any(),eq("en"))).thenThrow(new org.springframework.web.client.ResourceAccessException("timeout"));
        when(sarvam.localTranscript(any(),eq("en"))).thenReturn("sell 2 kg of rice");
        doReturn(objectMapper.readTree("{\"op\":\"sale\"}")).when(intents)
                .plan(anyString(),anyString(),anyString(),any(ShopIntent.Snapshot.class),anyString(),any());
        handler.handleTextMessage(s,new TextMessage(objectMapper.createObjectNode().put("type","audio").put("data",new byte[4096]).toString()));
        handler.handleTextMessage(s,new TextMessage("{\"type\":\"audio_end\"}"));
        assertEquals("local",lastEvent(s,"transcript").path("recognizer").asText());
        assertTrue(lastEvent(s,"reply").path("reviewSpeech").asBoolean());
        verify(intents,never()).plan(anyString(),anyString(),anyString(),any(),anyString(),any());
        assertTrue(lastEvent(s,"reply").path("spokenReply").asText().contains("Nothing was saved"));
        verify(sarvam,never()).selectTool(anyString(),any());
    }

    // Real ShopIntent and WebSocket. Stub only provider output, never write to a live shop.
    private void guidePlanner(String json) {
        var real=new ShopIntent(products,customers,saleRepository,objectMapper,sarvam);
        doAnswer(a->real.plan(a.getArgument(0),a.getArgument(1),a.getArgument(2),
                a.getArgument(3),a.getArgument(4),a.getArgument(5))).when(intents).plan(anyString(),anyString(),anyString(),any(ShopIntent.Snapshot.class),anyString(),any());
        var response=objectMapper.createObjectNode().put("finish_reason","stop");
        response.putObject("message").put("content",json);
        doReturn(response).when(sarvam).streamShop(any(),any(),any());
    }

    private void guideRice(){
        var p=products.findByShopIdAndNameIgnoreCase(shop.getId(),"Rice").orElseThrow();
        p.setPrice(BigDecimal.valueOf(50));
        products.save(p);
        guidePlanner("""
            {"op":"sale","customer":"","items":[{"name":"Rice","qty":2,"unit":"kg"}]}
            """);
    }

    @Test void guidePaymentAcrossLanguages() throws Exception {
        guideRice();
        var s=connect();
        say(s,"Draft a sale of 2 kg rice.");
        assertEquals(100,lastEvent(s,"confirmation_card").at("/data/totalAmount").asInt());
        guidePlanner("{\"op\":\"payment\",\"method\":\"CASH\",\"full\":true}");
        for(String text:List.of("full cash","పూర్తిగా నగదు","పూర్తిగా నగదు చెల్లించారు. ఇంకా సేవ్ చేయవద్దు.")) {
            ask(s,text);
            var data=lastEvent(s,"reply").path("data");
            assertEquals("CASH",data.path("mode").asText());
            assertEquals(100,data.path("paid").asInt());
        }
        say(s,"cancel");
        assertTrue(saleRepository.findByShopIdOrderByCreatedAtDesc(shop.getId()).isEmpty());
    }

    @Test void guideDraftOnly() throws Exception {
        guideRice();
        var s=connect();
        say(s,"Prepare a sale draft for 2 kg rice. Do not save yet.");
        assertEquals(100,lastEvent(s,"confirmation_card").at("/data/totalAmount").asInt());
        assertTrue(saleRepository.findByShopIdOrderByCreatedAtDesc(shop.getId()).isEmpty());
    }

    @Test void guideCorrectionWithPlanner() throws Exception {
        guideRice();
        inventoryService.createProduct(shop.getId(),ProductRequest.builder().name("Sugar").category("Groceries")
                .quantity(BigDecimal.TEN).price(BigDecimal.valueOf(100)).unit("kg").build());
        guidePlanner("""
            {"op":"sale","customer":"","items":[{"name":"Rice","qty":2,"unit":"kg"},{"name":"Sugar","qty":3,"unit":"kg"}]}
            """);
        var s=connect();
        say(s,"Draft a sale of 2 kg rice and 3 kg sugar");
        assertEquals(400,lastEvent(s,"confirmation_card").at("/data/totalAmount").asInt());
        guidePlanner("{}");
        String revisedId=null;
        for(int n=0;n<2;n++) {
            if(n==1) { guidePlanner("{\"op\":\"payment\",\"method\":\"CASH\",\"full\":true}"); say(s,"full cash"); }
            guidePlanner("{\"op\":\"correct\",\"items\":[{\"name\":\"Rice\",\"qty\":1,\"unit\":\"kg\"}]}");
            say(s,"Change rice to 1 kg.");
            var bill=lastEvent(s,"confirmation_card").path("data");
            assertEquals(350,bill.path("totalAmount").asInt());
            assertEquals(3,bill.at("/items/1/quantity").asInt());
            if(n==0) revisedId=bill.path("draftId").asText();
            else {
                assertEquals(revisedId,bill.path("draftId").asText());
                assertTrue(lastEvent(s,"reply").path("spokenReply").asText().contains("Still unsaved"));
            }
        }
        say(s,"cancel");
        assertEquals(10,products.findByShopIdAndNameIgnoreCase(shop.getId(),"Sugar").orElseThrow().getQuantity().intValue());
        assertTrue(saleRepository.findByShopIdOrderByCreatedAtDesc(shop.getId()).isEmpty());
    }

    @Test void guideTeluguDraftAndFollowup() throws Exception {
        guideRice();
        testLanguage="te";
        var s=connect();
        proposal(s,"2 కిలోల బియ్యం నగదుకు అమ్మడానికి బిల్లు తయారు చేయి. ఇంకా సేవ్ చేయవద్దు.",
                "{\"op\":\"sale\",\"customer\":\"\",\"items\":[{\"name\":\"Rice\",\"qty\":2,\"unit\":\"kg\"}],\"method\":\"CASH\",\"full\":true}",100);
        var original=lastEvent(s,"confirmation_card");
        proposal(s,"పూర్తిగా నగదు చెల్లించారు. ఇంకా సేవ్ చేయవద్దు.",
                "{\"op\":\"payment\",\"method\":\"CASH\",\"full\":true}",0);
        var draft=original.path("data");
        assertTrue(original.path("spokenReply").asText().contains("బిల్లు మొత్తం ₹100"));
        assertTrue(lastEvent(s,"reply").path("spokenReply").asText().contains("నగదు ద్వారా అందిన మొత్తం ₹100. బాకీ ₹0"));
        assertEquals("CASH",draft.path("selectedMode").asText());
        assertEquals(100,draft.path("selectedAmount").asInt());
        assertEquals(100,lastEvent(s,"reply").at("/data/paid").asInt());
        say(s,"cancel");
        assertTrue(saleRepository.findByShopIdOrderByCreatedAtDesc(shop.getId()).isEmpty());
    }

    @Test void guideReceivablesAndRepaymentWithPlannerEnabled() throws Exception {
        responses("""
            {"op":"debtors"}
            {"op":"debtors"}
            {"op":"debtors"}
            {"op":"highest"}
            {"op":"share","customer":"Suresh"}
            {"op":"share","a":190,"b":200}
            {"op":"repay","customer":"E2E TEST CUSTOMER 2312","amount":10,"method":"CASH"}
            {"op":"cancel"}
            {"op":"repay","customer":"Suresh","amount":50,"method":"UPI"}
            {"op":"cancel"}
            """);
        var s=connect();
        var c=debtor("Suresh",190);
        debtor("E2E TEST CUSTOMER 2312",10);
        payments.save(com.dukaanai.backend.entity.Payment.builder().shopId(shop.getId()).amount(BigDecimal.valueOf(400)).build());
        for(String text: List.of("Who has pending payments?", "Spending payments","Who has pendign paymnts?")){
            var r=ask(s,text);
            assertTrue(r.contains("200") && r.contains("Suresh") && r.contains("2312") && !r.contains("400"),r);
        }
        assertTrue(ask(s,"Who has the highest outstanding balance?").contains("190"));
        assertTrue(ask(s,"What percentage of total outstanding is that?").contains("95%"));
        assertTrue(ask(s,"190 is what percent of 200?").contains("95%"));
        assertTrue(ask(s,"E2E test customer 2312 paid ten rupees cash today.").contains("Remaining Khata ₹0"));
        say(s,"cancel");
        assertTrue(ask(s,"Suresh paid 50 rupees by UPI towards his Khata").contains("140"));
        say(s,"cancel");
        assertEquals(190,customers.findById(c.getId()).orElseThrow().getBalance().intValue());
        assertEquals(1,payments.findByShopIdOrderByCreatedAtDesc(shop.getId()).size());
        verify(sarvam,atLeastOnce()).streamShop(any(),any(),any());
    }

    @Test void guideExistingStockRequiresPriceIntent() throws Exception {
        responses("""
            {"op":"restock","items":[{"name":"Rice","qty":500,"unit":"g"}],"price":180}
            {"op":"stockPrice","selling":true}
            {"op":"cancel"}
            {"op":"restock","items":[{"name":"Rice","qty":500,"unit":"g"}],"keep":true}
            {"op":"cancel"}
            {"op":"restock","items":[{"name":"Rice","qty":500,"unit":"g"}]}
            {"op":"stockPrice","keep":true}
            """);
        var s=connect();
        var answer=ask(s,"Draft adding 500 grams of rice to stock at 180 rupees per kilogram. Do not save it");
        assertTrue(answer.contains("cost or selling"),answer);
        assertTrue(ask(s,"selling price").contains("170 to 180"));
        say(s,"cancel");
        assertTrue(ask(s,"Add 500 grams of rice; keep the current selling price unchanged").contains("170"));
        say(s,"cancel");
        ask(s,"Add 500 grams of rice to inventory");
        assertTrue(ask(s,"Keep it at 170 rupees per kg.").contains("170"));
        assertEquals(25,inventoryService.getProducts(shop.getId()).getFirst().getQuantity().intValue());
    }

    @Test void guideFilteredRecordsWithoutPlannerGuessing() throws Exception {
        responses("""
            {"op":"transactions","date":"2026-12-23","source":"sales","customer":"Suresh","credit":true}
            {"op":"transactions","date":"2026-12-23","source":"payments","method":"UPI","customer":"Suresh"}
            {"op":"transactions","date":"2026-12-23","source":"sales"}
            {"op":"activity"}
            {"op":"navigate"}
            {"op":"report","daysAgo":1}
            """);
        var s=connect();
        var date=java.time.LocalDateTime.of(2026,12,23,12,0);
        for(int n:List.of(190,190,70,70,70)) saleRepository.save(com.dukaanai.backend.entity.Sale.builder().shopId(shop.getId())
                .customerName(n==190?"Suresh":"Other").createdAt(date.plusHours(1)).totalAmount(BigDecimal.valueOf(n))
                .outstandingAmount(BigDecimal.valueOf(n)).build());
        payments.save(com.dukaanai.backend.entity.Payment.builder().shopId(shop.getId()).customerName("Suresh")
                .paymentMode("UPI").amount(BigDecimal.valueOf(200)).createdAt(date).build());
        assertTrue(ask(s,"How much did I sell to Suresh on credit on December 23, 2026, before repayments?").contains("380"));
        assertTrue(ask(s,"How much did Suresh pay by UPI on December 23, 2026?").contains("200"));
        assertTrue(ask(s,"How much did I sell on December 23, 2026?").contains("5 sales: ₹590"));
        assertTrue(ask(s,"In the Activity log, what is the latest recorded event, including previous days?").contains("sale to"));
        say(s,"Navigate to the Inventory page, not an inventory summary");
        assertEquals("inventory",lastEvent(s,"reply").at("/data/page").asText());
        assertTrue(ask(s,"What were my total sales yesterday?").contains(java.time.LocalDate.now(
                com.dukaanai.backend.service.ShopQuestions.INDIA).minusDays(1).toString()));
    }

    @Test void guideStockAndContextControls() throws Exception {
        responses("""
            {"op":"lookup","items":[{"name":"Rice"}]}
            {"op":"lookup","items":[{"name":"Rice"}]}
            {"op":"lookup","items":[{"name":"Rice"}]}
            {"op":"quote","items":[{"name":"Rice","qty":1,"unit":"kg"}]}
            {"op":"capacity","items":[{"name":"Rice","qty":2,"unit":"kg"}]}
            {"op":"subtract","a":13,"b":2}
            {"op":"threshold","items":[{"name":"Rice"}]}
            {"op":"low"}
            {"op":"lookup","items":[{"name":"Sugar"}]}
            {"op":"lookup","items":[{"name":"Aashirvaad Shudh Atta"},{"name":"Fortune Sunflower Oil"}]}
            {"op":"sale","items":[{"name":"Fortune Sunflower Oil","qty":1,"unit":"L"}],"customer":"","method":"CASH","full":true}
            {"op":"cancel"}
            {"op":"sale","items":[{"name":"Fortune Sunflower Oil","qty":1,"unit":"L"}],"customer":"","method":"CASH","full":true}
            {"op":"cancel"}
            {"op":"sale","items":[{"name":"Fortune Sunflower Oil","qty":1,"unit":"L"}],"customer":"","method":"CASH","full":true}
            {"op":"cancel"}
            {"op":"sale","items":[{"name":"Rice","qty":1,"unit":"kg"}],"customer":"Suresh","method":"CASH","amount":190}
            {"op":"cancel"}
            """);
        var rice=products.findByShopIdAndNameIgnoreCase(shop.getId(),"Rice").orElseThrow();
        rice.setPrice(BigDecimal.valueOf(190));
        rice.setQuantity(BigDecimal.valueOf(7));
        rice.setMinStock(BigDecimal.valueOf(3));
        products.save(rice);
        for(String name: List.of("Sugar","Fortune Sunflower Oil","Aashirvaad Shudh Atta")) {
            boolean oil=name.contains("Oil");
            inventoryService.createProduct(shop.getId(),ProductRequest.builder().name(name).category("Food")
                    .unit(oil?"L":name.equals("Sugar")?"kg":"bags").quantity(BigDecimal.valueOf(oil?15:10))
                    .price(BigDecimal.valueOf(oil?2:100)).minStock(BigDecimal.ONE).build());
        }
        var s=connect();
        for (var query:List.of("Rice stock","चावल कितना है?","నా దగ్గర బియ్యం stock-లో ఉందా?"))
            assertTrue(ask(s,query).contains("7 kg"));
        assertTrue(ask(s,"1 kg price").contains("190"));
        assertTrue(ask(s,"If I sell 2 kg of it, how many kg would remain? This is hypothetical; do not change any records.").contains("5 kg"));
        assertTrue(ask(s,"If I start with 13 kg rice and sell 2 kg how much is left?").contains("11"));
        assertTrue(ask(s,"How many kilograms of rice can I sell before reaching minimum stock?").contains("4 kg"));
        assertTrue(ask(s,"Are any products low on stock?").contains("0 of 4"));
        assertTrue(ask(s,"And sugar?").contains("10 kg"));
        var both=ask(s,"Stock of Aashirvaad Shudh Atta and Fortune Sunflower Oil?");
        assertTrue(both.contains("10 bags") && both.contains("15 L"),both);
        for(String query: List.of("Draft a cash sale of 1 litre Fortune Sunflower Oil",
                "Craft a cash sale of 1 liter Fortune sunflower oil, do not say it.","Draft a cash sale of 1 L Fortune Sunflower Oil")) {
            say(s,query);
            var draft=lastEvent(s,"confirmation_card").path("data");
            assertEquals("CASH",draft.path("selectedMode").asText());
            assertEquals(2,draft.path("selectedAmount").asInt());
            say(s,"cancel");
        }
        say(s,"Sold 1 kg rice to Suresh for 190 rupees, received 190 cash.");
        assertEquals(190,lastEvent(s,"confirmation_card").at("/data/selectedAmount").asInt());
        say(s,"cancel");
        assertTrue(saleRepository.findByShopIdOrderByCreatedAtDesc(shop.getId()).isEmpty());
    }

    @Test void guideHypotheticalBalanceAndRepaymentClarification() throws Exception {
        responses("""
            {"op":"dues","customer":"Ramesh"}
            {"op":"dues","customer":"@last","amount":20}
            {"op":"subtract","a":10,"b":10,"currency":true}
            {"op":"clarify","answer":"How much was paid?"}
            """);
        var s=connect();
        var c=debtor("Ramesh",50);
        assertTrue(ask(s,"What does Ramesh owe?").contains("50"));
        assertTrue(ask(s,"If he paid 20 how much would be left?").contains("30"));
        assertEquals(50,customers.findById(c.getId()).orElseThrow().getBalance().intValue());
        assertTrue(ask(s,"Ramu owed 10 yesterday and paid 10 today.").contains("₹0"));
        assertTrue(ask(s,"Ramesh paid towards his Khata").contains("How much"));
        assertTrue(payments.findByShopIdOrderByCreatedAtDesc(shop.getId()).isEmpty());
    }

    @Test void guideDraftDoesNotOverrideNegation() throws Exception {
        guideRice();
        var s=connect();
        proposal(s,"Do not prepare a draft. How much would 2 kg rice cost?",
                "{\"op\":\"quote\",\"items\":[{\"name\":\"Rice\",\"qty\":2,\"unit\":\"kg\"}]}",0);
        assertTrue(lastEvent(s,"reply").path("spokenReply").asText().contains("100"));
    }

    @Test void guidePartialRecognitionAndNameSafety() throws Exception {
        responses("""
            {"op":"repay","customer":"ETU test customer 2312","amount":10,"method":"CASH"}
            {"op":"repay","customer":"Suresh","amount":50}
            {"op":"payment","method":"UPI"}
            {"op":"cancel"}
            {"op":"highest"}
            {"op":"repay","customer":"Suresh","amount":50,"method":"UPI"}
            {"op":"cancel"}
            """);
        var s=connect();
        debtor("E2E TEST CUSTOMER 2312",10);
        debtor("Suresh",190);
        assertTrue(ask(s,"ETU test customer 2312 paid 10 rupees cash today.").contains("exact"));
        assertTrue(ask(s,"Suresh paid 50 rupees towards his Khata").contains("cash or UPI"));
        assertTrue(ask(s,"UPI").contains("Remaining Khata ₹140"));
        say(s,"cancel");
        assertTrue(ask(s,"Who has the highest outstanding balance?").contains("Suresh"));
        assertTrue(ask(s,"Record a 50 rupee UPI repayment").contains("Remaining Khata ₹140"));
        say(s,"cancel");
        assertTrue(payments.findByShopIdOrderByCreatedAtDesc(shop.getId()).isEmpty());
    }

    private String testLanguage="en";
    // Simulated provider boundary. Exercise the real planner, websocket and disposable shop.
    private void proposal(WebSocketSession session,String request,String json,int total) throws Exception {
        guidePlanner(json);
        clearInvocations(session,sarvam);
        handler.handleTextMessage(session,new TextMessage(objectMapper.createObjectNode()
                .put("type","text_query").put("text",request).put("language",testLanguage).toString()));
        var calls=ArgumentCaptor.forClass(com.fasterxml.jackson.databind.node.ArrayNode.class);
        verify(sarvam).streamShop(calls.capture(),any(),any());
        var input=objectMapper.readTree(calls.getValue().at("/1/content").asText());
        assertEquals(request,input.path("current").asText());
        assertEquals(testLanguage,input.path("language").asText());
        if (java.util.Set.of("correct","payment","append","cancel").contains(objectMapper.readTree(json).path("op").asText())) {
            var pending=objectMapper.readTree(input.path("pending").asText());
            assertEquals("sale",pending.path("kind").asText());
            assertTrue(pending.path("total").asDouble()>0);
            assertFalse(pending.path("items").isEmpty());
        }
        if(total>0) assertEquals(total,lastEvent(session,"confirmation_card").at("/data/totalAmount").asInt());
        else assertThrows(AssertionError.class,()->lastEvent(session,"confirmation_card"));
        assertTrue(saleRepository.findByShopIdOrderByCreatedAtDesc(shop.getId()).isEmpty());
    }
    @Test void intentClarificationSurvivesAnAsideAndStreamsOnlyOneHistoryEntry() throws Exception {
        guideRice();
        var session=connect();
        proposal(session,"Prepare a sale draft for rice",
                "{\"op\":\"clarify\",\"answer\":\"How many kilos?\"}",0);
        doAnswer(call -> {
            java.util.function.Consumer<String> preview=call.getArgument(2);
            preview.accept("Sure,");
            preview.accept("Sure, take your time");
            var result=objectMapper.createObjectNode().put("finish_reason","stop");
            result.putObject("message").put("content","{\"op\":\"advice\",\"answer\":\"Sure, take your time.\"}");
            return result;
        }).when(sarvam).streamShop(any(),any(),any());
        say(session,"One second yaar, the phone is ringing.");
        assertEquals("Sure, take your time",lastEvent(session,"reply_preview").path("text").asText());
        assertEquals("Sure, take your time.",lastEvent(session,"reply").path("spokenReply").asText());
        assertEquals(2,history.read(shop.getId(),owner.getId(),null,null).turns().size());
        proposal(session,"I'm back, make it 2 kg.",
                "{\"op\":\"sale\",\"customer\":\"\",\"items\":[{\"name\":\"Rice\",\"qty\":2,\"unit\":\"kg\"}]}",100);
    }

    @Test void intentConversationKeepsTheBillAndDoesNotTreatThanksAsApproval() throws Exception {
        guideRice();
        var session=connect();
        proposal(session,"Prepare a 2 kg rice bill, full cash",
                "{\"op\":\"sale\",\"customer\":\"\",\"items\":[{\"name\":\"Rice\",\"qty\":2,\"unit\":\"kg\"}],\"method\":\"CASH\",\"full\":true}",100);
        proposal(session,"Long day today, yaar",
                "{\"op\":\"advice\",\"answer\":\"Sounds tiring. Got a minute for chai?\"}",0);
        assertEquals("Sounds tiring. Got a minute for chai?", lastEvent(session,"reply").path("spokenReply").asText());
        // A bad planner response must never turn a casual acknowledgement into a transaction.
        proposal(session,"Thanks, sounds good", "{\"op\":\"confirm\"}",0);
        assertTrue(lastEvent(session,"reply").path("spokenReply").asText().contains("Nothing saved"));
        proposal(session,"Actually make it 3 kg",
                "{\"op\":\"correct\",\"items\":[{\"name\":\"Rice\",\"qty\":3,\"unit\":\"kg\"}]}",150);
        assertFalse(lastEvent(session,"confirmation_card").path("data").has("selectedMode"));
    }

    @Test void intentPayment() throws Exception {
        guideRice();
        inventoryService.createProduct(shop.getId(),ProductRequest.builder().name("Sugar").category("Groceries")
                .quantity(BigDecimal.TEN).price(BigDecimal.valueOf(100)).unit("kg").build());
        var session=connect();
        proposal(session, "Prepare a sale draft for 2 kg rice. Do not save yet.",
                "{\"op\":\"sale\",\"items\":[{\"name\":\"Rice\",\"qty\":2,\"unit\":\"kg\"}],\"customer\":\"\"}", 100);
        proposal(session, "Actually, make that 3 kg of rice instead of 2 kg. Don't save it yet.",
                "{\"op\":\"correct\",\"items\":[{\"name\":\"Rice\",\"qty\":3,\"unit\":\"kg\"}]}", 150);
        proposal(session, "The customer paid 100 by UPI and will pay the remaining 50 later. Don't save yet.",
                "{\"op\":\"payment\",\"method\":\"UPI\",\"amount\":100,\"due\":50}", 0);
        assertEquals(50,lastEvent(session,"reply").at("/data/due").asInt());
        assertEquals(100,lastEvent(session,"reply").at("/data/paid").asInt());
        assertEquals("UPI",lastEvent(session,"reply").at("/data/mode").asText());
        proposal(session, "100 by UPI",
                "{\"op\":\"payment\",\"method\":\"UPI\",\"amount\":100}", 0);
        assertEquals(50,lastEvent(session,"reply").at("/data/due").asInt());
        assertEquals(100,lastEvent(session,"reply").at("/data/paid").asInt());
        assertEquals("UPI",lastEvent(session,"reply").at("/data/mode").asText());
    }

    @Test void intentTwoLines() throws Exception {
        guideRice();
        inventoryService.createProduct(shop.getId(),ProductRequest.builder().name("Sugar").category("Groceries")
                .quantity(BigDecimal.TEN).price(BigDecimal.valueOf(100)).unit("kg").build());
        var session=connect();
        proposal(session, "Bill 1 kg rice and 1 kg sugar",
                "{\"op\":\"sale\",\"items\":[{\"name\":\"Rice\",\"qty\":1,\"unit\":\"kg\"},{\"name\":\"Sugar\",\"qty\":1,\"unit\":\"kg\"}],\"customer\":\"\"}", 150);
        proposal(session, "Actually make the sugar 2 kilos, but keep the rice the same. Don't save yet.",
                "{\"op\":\"correct\",\"items\":[{\"name\":\"Sugar\",\"qty\":2,\"unit\":\"kg\"}]}", 250);
    }

    @Test void intentHalf() throws Exception {
        guideRice();
        inventoryService.createProduct(shop.getId(),ProductRequest.builder().name("Sugar").category("Groceries")
                .quantity(BigDecimal.TEN).price(BigDecimal.valueOf(100)).unit("kg").build());
        var session=connect();
        proposal(session, "A customer wants half a kilo of rice. Prepare the bill but don't save it.",
                "{\"op\":\"sale\",\"items\":[{\"name\":\"Rice\",\"qty\":0.5,\"unit\":\"kg\"}],\"customer\":\"\"}", 25);
    }

    @Test void intentDecimal() throws Exception {
        guideRice();
        inventoryService.createProduct(shop.getId(),ProductRequest.builder().name("Sugar").category("Groceries")
                .quantity(BigDecimal.TEN).price(BigDecimal.valueOf(100)).unit("kg").build());
        var session=connect();
        proposal(session, "Prepare a sale draft for 0.5 kg rice. Do not save yet.",
                "{\"op\":\"sale\",\"items\":[{\"name\":\"Rice\",\"qty\":0.5,\"unit\":\"kg\"}],\"customer\":\"\"}", 25);
    }

    @Test void intentMixed() throws Exception {
        guideRice();
        inventoryService.createProduct(shop.getId(),ProductRequest.builder().name("Sugar").category("Groceries")
                .quantity(BigDecimal.TEN).price(BigDecimal.valueOf(100)).unit("kg").build());
        var session=connect();
        proposal(session, "A customer wants two kilos of rice and a kilo of sugar. Make the bill, but don't save it yet.",
                "{\"op\":\"sale\",\"items\":[{\"name\":\"Rice\",\"qty\":2,\"unit\":\"kg\"},{\"name\":\"Sugar\",\"qty\":1,\"unit\":\"kg\"}],\"customer\":\"\"}", 200);
    }

    @Test void intentGrams() throws Exception {
        guideRice();
        inventoryService.createProduct(shop.getId(),ProductRequest.builder().name("Sugar").category("Groceries")
                .quantity(BigDecimal.TEN).price(BigDecimal.valueOf(100)).unit("kg").build());
        var session=connect();
        proposal(session, "Draft 200 grams sugar",
                "{\"op\":\"sale\",\"items\":[{\"name\":\"Sugar\",\"qty\":0.2,\"unit\":\"kg\"}],\"customer\":\"\"}", 20);
        proposal(session, "Actually, make it 500 grams instead. Don't save it yet.",
                "{\"op\":\"correct\",\"items\":[{\"name\":\"Sugar\",\"qty\":0.5,\"unit\":\"kg\"}]}", 50);
    }

    @Test void intentHindi() throws Exception {
        guideRice();
        inventoryService.createProduct(shop.getId(),ProductRequest.builder().name("Sugar").category("Groceries")
                .quantity(BigDecimal.TEN).price(BigDecimal.valueOf(100)).unit("kg").build());
        var session=connect();
        proposal(session, "Chawal 2 kilo ka bill banao, abhi save mat karo.",
                "{\"op\":\"sale\",\"items\":[{\"name\":\"Rice\",\"qty\":2,\"unit\":\"kg\"}],\"customer\":\"\"}", 100);
    }

    @Test void intentHindiUI() throws Exception {
        testLanguage="hi";
        intentHindi();
    }

    @Test void intentClarify() throws Exception {
        guideRice();
        inventoryService.createProduct(shop.getId(),ProductRequest.builder().name("Sugar").category("Groceries")
                .quantity(BigDecimal.TEN).price(BigDecimal.valueOf(100)).unit("kg").build());
        var session=connect();
        proposal(session, "Prepare a sale draft for rice. Don't save it yet.",
                "{\"op\":\"clarify\",\"answer\":\"What quantity of rice should I use?\"}", 0);
        proposal(session, "2 kilos, don't save it yet.",
                "{\"op\":\"sale\",\"items\":[{\"name\":\"Rice\",\"qty\":2,\"unit\":\"kg\"}],\"customer\":\"\"}", 100);
    }

    @Test void intentAppend() throws Exception {
        guideRice();
        inventoryService.createProduct(shop.getId(),ProductRequest.builder().name("Sugar").category("Groceries")
                .quantity(BigDecimal.TEN).price(BigDecimal.valueOf(100)).unit("kg").build());
        var session=connect();
        proposal(session, "Prepare a bill for 1 kg rice",
                "{\"op\":\"sale\",\"items\":[{\"name\":\"Rice\",\"qty\":1,\"unit\":\"kg\"}],\"customer\":\"\"}", 50);
        proposal(session, "Add 500 grams of sugar to the same bill, but don't save it yet.",
                "{\"op\":\"append\",\"items\":[{\"name\":\"Sugar\",\"qty\":0.5,\"unit\":\"kg\"}]}", 100);
    }

    @Test void intentDecimalAppend() throws Exception {
        guideRice();
        inventoryService.createProduct(shop.getId(),ProductRequest.builder().name("Sugar").category("Groceries")
                .quantity(BigDecimal.TEN).price(BigDecimal.valueOf(100)).unit("kg").build());
        var session=connect();
        proposal(session, "Prepare a bill for 1 kg rice",
                "{\"op\":\"sale\",\"items\":[{\"name\":\"Rice\",\"qty\":1,\"unit\":\"kg\"}],\"customer\":\"\"}", 50);
        proposal(session, "Add 0.5 kg sugar to the bill.",
                "{\"op\":\"append\",\"items\":[{\"name\":\"Sugar\",\"qty\":0.5,\"unit\":\"kg\"}]}", 100);
    }

    @Test void intentCancel() throws Exception {
        guideRice();
        inventoryService.createProduct(shop.getId(),ProductRequest.builder().name("Sugar").category("Groceries")
                .quantity(BigDecimal.TEN).price(BigDecimal.valueOf(100)).unit("kg").build());
        var session=connect();
        proposal(session, "Prepare a bill for 1 kg rice",
                "{\"op\":\"sale\",\"items\":[{\"name\":\"Rice\",\"qty\":1,\"unit\":\"kg\"}],\"customer\":\"\"}", 50);
        proposal(session, "The customer changed their mind. Cancel this bill, don't save it.",
                "{\"op\":\"cancel\"}", 0);
        assertNotNull(lastEvent(session,"sale_cancelled"));
    }

    @Test void intentBudget() throws Exception {
        guideRice();
        inventoryService.createProduct(shop.getId(),ProductRequest.builder().name("Sugar").category("Groceries")
                .quantity(BigDecimal.TEN).price(BigDecimal.valueOf(100)).unit("kg").build());
        var session=connect();
        proposal(session, "What is the price of 2 kg rice and 1 kg sugar?",
                "{\"op\":\"quote\",\"items\":[{\"name\":\"Rice\",\"qty\":2,\"unit\":\"kg\"},{\"name\":\"Sugar\",\"qty\":1,\"unit\":\"kg\"}]}", 0);
        proposal(session, "A customer wants 50 rupees' worth of rice. Make a draft, but don't save it yet.",
                "{\"op\":\"budgetSale\",\"name\":\"Rice\",\"amount\":50}", 50);
    }

    @Test void intentQuote() throws Exception {
        guideRice();
        inventoryService.createProduct(shop.getId(),ProductRequest.builder().name("Sugar").category("Groceries")
                .quantity(BigDecimal.TEN).price(BigDecimal.valueOf(100)).unit("kg").build());
        var session=connect();
        proposal(session, "Price of 1 kg sugar?",
                "{\"op\":\"quote\",\"items\":[{\"name\":\"Sugar\",\"qty\":1,\"unit\":\"kg\"}]}", 0);
        proposal(session, "What about rice?",
                "{\"op\":\"quote\",\"items\":[{\"name\":\"Rice\",\"qty\":1,\"unit\":\"kg\"}]}", 0);
        assertTrue(lastEvent(session,"reply").path("spokenReply").asText().contains("50"));
    }


    @Test void intentBudgetClarification() throws Exception {
        guideRice();
        var session=connect();
        proposal(session,"A customer wants 50 rupees' worth of rice. Make a draft, but don't save it yet.",
                "{\"op\":\"clarify\",\"answer\":\"What quantity of rice should I use?\"}",0);
        proposal(session,"Enough to cost 50 rupees at the shop's selling price.",
                "{\"op\":\"budgetSale\",\"name\":\"Rice\",\"amount\":50}",50);
    }

    @Test void intentRejectWrongScale() throws Exception {
        guideRice();
        proposal(connect(),"Draft 2 grams rice",
                "{\"op\":\"sale\",\"customer\":\"\",\"items\":[{\"name\":\"Rice\",\"qty\":2,\"unit\":\"kg\"}]}",0);
    }

    @Test void intentInvalidSplitPreservesBill() throws Exception {
        guideRice();
        var session=connect();
        proposal(session,"Make a bill for 3 kg rice",
                "{\"op\":\"sale\",\"customer\":\"\",\"items\":[{\"name\":\"Rice\",\"qty\":3,\"unit\":\"kg\"}]}",150);
        proposal(session,"Paid 100 by UPI and 60 due",
                "{\"op\":\"payment\",\"method\":\"UPI\",\"amount\":100,\"due\":60}",0);
        assertTrue(lastEvent(session,"reply").path("spokenReply").asText().contains("do not match"));
        proposal(session,"100 by UPI",
                "{\"op\":\"payment\",\"method\":\"UPI\",\"amount\":100}",0);
        assertEquals(50,lastEvent(session,"reply").at("/data/due").asInt());
    }

    private WebSocketSession reviewShop() throws Exception {
        var rice=products.findByShopIdAndNameIgnoreCase(shop.getId(),"Rice").orElseThrow();
        rice.setQuantity(new BigDecimal("99"));
        rice.setPrice(new BigDecimal("50"));
        products.save(rice);
        inventoryService.createProduct(shop.getId(),ProductRequest.builder().name("Sugar").category("Food")
                .unit("kg").quantity(BigDecimal.TEN).price(new BigDecimal("100")).build());
        return connect();
    }

    @Test void reviewStaleQuoteAndShortage() throws Exception {
        var session=reviewShop();
        responses("""
            {"op":"quote","items":[{"name":"Rice","qty":2,"unit":"kg"}]}
            {"op":"quote","items":[{"name":"@last","qty":2,"unit":"kg"}]}
            {"op":"capacity","items":[{"name":"Sugar","qty":12,"unit":"kg"}]}
            """);
        assertTrue(ask(session,"How much for 2 kg of rice?").contains("₹100"));
        assertTrue(ask(session,"And what about 3 kg?").contains("₹150"));
        assertTrue(ask(session,"Do I have 12 kg sugar?").contains("2 kg short"));
        assertTrue(saleRepository.findByShopIdOrderByCreatedAtDesc(shop.getId()).isEmpty());
    }

    @Test void reviewSplitPaymentRetainsMethod() throws Exception {
        var session=reviewShop();
        responses("""
            {"op":"sale","customer":"Meena","items":[{"name":"Rice","qty":5,"unit":"kg"}]}
            {"op":"payment","method":"CASH"}
            {"op":"payment","amount":150,"due":100}
            {"op":"cancel"}
            """);
        say(session,"Draft 5 kg rice for Meena.");
        say(session,"She paid part in cash");
        say(session,"150 now, remaining 100 later");
        var data=lastEvent(session,"reply").path("data");
        assertEquals("CASH",data.path("mode").asText());
        assertEquals(150,data.path("paid").asInt());
        assertEquals(100,data.path("due").asInt());
        say(session,"Cancel this bill");
        assertTrue(saleRepository.findByShopIdOrderByCreatedAtDesc(shop.getId()).isEmpty());
    }

    @Test void reviewRestockCannotInventSuccess() throws Exception {
        var session=reviewShop();
        responses("""
            {"op":"restock","items":[{"name":"Sugar","qty":2,"unit":"kg"}],"keep":true}
            {"op":"advice","answer":"I've updated your stock. Added 2 kg sugar successfully."}
            """);
        say(session,"Prepare to add 2 kg sugar at the current price");
        String status=ask(session,"Did you already do that?");
        assertTrue(status.contains("not saved"),status);
        assertEquals(10,products.findByShopIdAndNameIgnoreCase(shop.getId(),"Sugar").orElseThrow().getQuantity().intValue());
    }

    @Test void reviewStaleTurnCannotReachPlanner() throws Exception {
        var session=reviewShop();
        responses("""
            {"op":"advice","answer":"Hello!"}
            {"op":"advice","answer":"Late"}
            """);
        for(int turn:new int[]{7,6,7}) handler.handleTextMessage(session,new TextMessage(
                objectMapper.createObjectNode().put("type","text_query").put("turn",turn).put("text","Hi").toString()));
        assertEquals(7,lastEvent(session,"reply").path("turn").asInt());
        assertEquals("Hello!",lastEvent(session,"reply").path("spokenReply").asText());
        verify(sarvam).streamShop(any(),any(),any());
    }

    @Test void reviewSplitCorrectionAndInconsistentPayment() throws Exception {
        var session=reviewShop();
        responses("""
            {"op":"sale","customer":"Meena","items":[{"name":"Rice","qty":5,"unit":"kg"}]}
            {"op":"payment","method":"CASH","amount":150,"due":100}
            {"op":"payment","amount":120,"due":100}
            {"op":"payment","due":80}
            """);
        say(session,"Please draft five kg rice for Meena");
        say(session,"150 cash and 100 due");
        var payment=lastEvent(session,"reply").path("data");
        assertEquals(150,payment.path("paid").asInt());
        assertEquals(100,payment.path("due").asInt());
        assertTrue(ask(session,"120 now, 100 due").contains("do not match"));
        say(session,"Actually only 80 is due");
        var revised=lastEvent(session,"reply").path("data");
        assertEquals("CASH",revised.path("mode").asText());
        assertEquals(170,revised.path("paid").asInt());
        assertTrue(saleRepository.findByShopIdOrderByCreatedAtDesc(shop.getId()).isEmpty());
    }

    @Test void reviewMultilingualQuoteChanges() throws Exception {
        var session=reviewShop();
        responses("""
            {"op":"quote","items":[{"name":"Rice","qty":2,"unit":"kg"}]}
            {"op":"quote","items":[{"name":"@last","qty":2,"unit":"kg"}]}
            {"op":"quote","items":[{"name":"@last","qty":3,"unit":"kg"}]}
            """);
        assertTrue(ask(session,"How much for 2 kg rice?").contains("₹100"));
        assertTrue(ask(session,"और तीन किलो?").contains("₹150"));
        assertTrue(ask(session,"మరి రెండు కిలోలు?").contains("₹100"));
    }

    @Test void personalTurnMustNotReviveOldSugarRequest() throws Exception {
        var session=reviewShop();
        responses("""
            {"op":"lookup","items":[{"name":"Sugar"}]}
            {"op":"advice","answer":"No open draft right now. If you want to add Sugar to stock, just tell me how much and in what unit."}
            {"op":"draftStatus"}
            """);
        var revised=objectMapper.createObjectNode().put("finish_reason","stop");
        revised.putObject("message").put("content","""
            {"op":"advice","answer":"Can you take a short break to eat?"}
            """);
        when(sarvam.shopCompletion(any(),any(),anyBoolean())).thenReturn(revised);
        say(session,"How much sugar is left?");
        assertEquals("Can you take a short break to eat?",ask(session,"I haven't eaten food. I need to eat food."));
        ((com.fasterxml.jackson.databind.node.ObjectNode)revised.path("message")).put("content","""
            {"op":"confirm"}
            """);
        assertEquals("Could you say that another way?",ask(session,"Sipravdi."));
        assertTrue(saleRepository.findByShopIdOrderByCreatedAtDesc(shop.getId()).isEmpty());
    }

    @Test void chatDuringStockReviewKeepsDraft() throws Exception {
        var session=reviewShop();
        responses("""
            {"op":"restock","items":[{"name":"Sugar","qty":2,"unit":"kg"}],"keep":true}
            {"op":"advice","answer":"A break sounds good. What would you like to eat?"}
            {"op":"draftStatus"}
            """);
        say(session,"Prepare to add 2 kg sugar at the current price");
        assertTrue(ask(session,"I'm hungry").contains("eat?"));
        assertTrue(ask(session,"Is the stock change saved?").contains("not saved"));
        assertEquals(10,products.findByShopIdAndNameIgnoreCase(shop.getId(),"Sugar").orElseThrow().getQuantity().intValue());
    }
}
