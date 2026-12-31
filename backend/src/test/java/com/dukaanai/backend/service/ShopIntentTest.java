package com.dukaanai.backend.service;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;
import com.dukaanai.backend.service.impl.SarvamAIService;
import com.fasterxml.jackson.databind.*;
import com.fasterxml.jackson.databind.node.*;
import org.junit.jupiter.api.Test;
import org.springframework.web.client.ResourceAccessException;

class ShopIntentTest {
    private final ObjectMapper mapper = new ObjectMapper();
    private final SarvamAIService api = mock(SarvamAIService.class);
    private final ShopIntent planner = new ShopIntent(null, null, null, mapper, api);

    private ObjectNode request() {
        var input = mapper.createObjectNode().put("current", "How much tea is left?").put("pending","none");
        input.putArray("history");
        return input;
    }

    private ObjectNode response(String json) {
        var choice = mapper.createObjectNode().put("finish_reason","stop");
        choice.putObject("message").put("content",json);
        return choice;
    }

    @Test void simpleLookupIsOneFastCall() {
        when(api.shopCompletion(any(),any(),eq(false))).thenReturn(response("""
                {"op":"lookup","items":[{"name":"Tea"}]}
                """));
        assertEquals("lookup",planner.select(request()).path("op").asText());
        verify(api).shopCompletion(any(),argThat(f -> f.at("/json_schema/strict").asBoolean()),eq(false));
        verifyNoMoreInteractions(api);
    }

    @Test void incompleteTransactionReplansOnceWithoutExecuting() {
        when(api.shopCompletion(any(),any(),eq(false))).thenReturn(response("""
                {"op":"sale","customer":"Raj","items":[{"name":"Tea"}]}
                """));
        when(api.shopCompletion(any(),any(),eq(true))).thenReturn(response("""
                {"op":"clarify","answer":"How many packs of tea?"}
                """));
        assertEquals("clarify",planner.select(request()).path("op").asText());
        verify(api,times(2)).shopCompletion(any(),any(),anyBoolean());
    }

    @Test void rejectedOutputsCannotAuthorizeWrites() {
        for (String invalid : new String[]{
                "{\"op\":\"confirm\",\"shopId\":\"foreign\"}", "{\"op\":\"list\",\"shopId\":\"foreign\"}",
                "{\"op\":\"sale\",\"items\":[],\"customer\":\"Raj\"}",
                "{\"op\":\"list\",\"op\":\"low\"}", "{\"op\":\"low\"} {}",
                "{\"op\":\"repay\",\"amount\":\"50\",\"customer\":\"Raj\"}"}) {
            when(api.shopCompletion(any(),any(),anyBoolean())).thenReturn(response(invalid));
            assertEquals("unavailable",planner.select(request()).path("op").asText());
        }
    }

    @Test void reasoningCanEscalateOnAmbiguity() {
        when(api.shopCompletion(any(),any(),eq(false))).thenReturn(response("{\"op\":\"reconsider\"}"));
        when(api.shopCompletion(any(),any(),eq(true))).thenReturn(response("{\"op\":\"list\"}"));
        assertEquals("list",planner.select(request()).path("op").asText());
    }

    @Test void truncatedContextCallRetriesWithoutThinking() {
        var input = request().put("pending","Sale");
        input.withArray("history").addArray().add("Tea").add("Bill ready");
        var cut = response("{\"op\":\"cancel\"}");
        when(api.shopCompletion(any(),any(),eq(true))).thenReturn(cut.put("finish_reason","length"));
        when(api.shopCompletion(any(),any(),eq(false))).thenReturn(response("{\"op\":\"low\"}"));
        assertEquals("low",planner.select(input).path("op").asText());
        verify(api).shopCompletion(any(),any(),eq(true));
    }

    @Test void timeoutStopsAfterTwoAttempts() {
        when(api.shopCompletion(any(),any(),anyBoolean())).thenThrow(new ResourceAccessException("timeout"));
        assertEquals("unavailable",planner.select(request()).path("op").asText());
        verify(api,times(2)).shopCompletion(any(),any(),anyBoolean());
    }

    @Test void inventedQuantitiesAndProductsRequireClarification() throws Exception {
        JsonNode sale = mapper.readTree("""
                {"op":"sale","customer":"Anu","items":[{"name":"Tea","qty":1}]}
                """);
        assertNotNull(DraftEvidence.missing(sale, "Prepare a bill for Anu for tea"));
        assertNotNull(DraftEvidence.missing(sale, "Bill Anu for 11 packs of tea"));
        assertNull(DraftEvidence.missing(sale, "Bill Anu for one packet of tea"));
        assertNotNull(DraftEvidence.missing(sale, "Bill Anu for 1 packet of coffee"));
        JsonNode stock = mapper.readTree("""
                {"op":"restock","items":[{"name":"Tea","qty":3}],"price":60}
                """);
        assertNotNull(DraftEvidence.missing(stock, "Add 3 packets at 60"));
        assertNotNull(DraftEvidence.missing(stock, "Add 3 packets of tea"));
        assertNull(DraftEvidence.missing(stock, "Add 3 packets of tea at 60"));
    }

    @Test void longRequestsUseReasoningAndMissingQuantityFailsClosed() {
        when(api.shopCompletion(any(),any(),eq(true))).thenReturn(response("""
                {"op":"sale","customer":"Anu","items":[{"name":"Tea","qty":5}]}
                """));
        JsonNode result = planner.select(request().put("current","Please prepare a bill for Anu for tea"));
        assertEquals("clarify", result.path("op").asText());
        verify(api).shopCompletion(any(),any(),eq(true));
        verifyNoMoreInteractions(api);
    }

    @Test void localQuantitiesAndNoDoubleCounting() throws Exception {
        JsonNode sale = mapper.readTree("""
                {"op":"sale","customer":"Customer","items":[{"name":"Rice","qty":1,"unit":"kg"},
                    {"name":"Sugar","qty":1,"unit":"kg"}]}
                """);
        assertNull(DraftEvidence.missing(sale,"కిలో బియ్యం కిలో చక్కెర"));
        assertNull(DraftEvidence.missing(sale,"एक किलो चावल और एक किलो चीनी"));
        assertNotNull(DraftEvidence.missing(sale,"1 kg rice and sugar"));
    }

    @Test void customerSwitchAndExpiry() throws Exception {
        var clock = mock(java.time.Clock.class);
        when(clock.instant()).thenReturn(java.time.Instant.EPOCH);
        var memory = new ShopIntent.Memory(clock);
        memory.remember("Anil?", "20", java.util.Map.of("customer","Anil"));
        memory.remember("What about Jaya?", "30", java.util.Map.of("customer","Jaya"));
        var plan = mapper.readTree("""
            {"op":"dues","customer":"@last","amount":10}
            """);
        assertEquals("Jaya",planner.resolveReferences(plan.deepCopy(),memory.snapshot()).path("customer").asText());
        when(clock.instant()).thenReturn(java.time.Instant.EPOCH.plusSeconds(1800));
        assertTrue(memory.snapshot().history().isEmpty());
        assertEquals("clarify",planner.resolveReferences(plan,memory.snapshot()).path("op").asText());
    }

    @Test void ambiguousReferencesAndWritesNeverReuseProducts() throws Exception {
        var memory = new ShopIntent.Memory();
        memory.remember("Tea?", "20", java.util.Map.of("product","Tea"));
        var plan = (ObjectNode)mapper.readTree("""
            {"op":"lookup","items":[{"name":"@last"}]}
            """);
        assertEquals("Tea",planner.resolveReferences(plan.deepCopy(),memory.snapshot()).at("/items/0/name").asText());
        assertEquals("clarify",planner.resolveReferences(plan.deepCopy().put("op","sale"),memory.snapshot()).path("op").asText());
        memory.remember("All?", "Many", ShopIntent.Memory.readSubjects(mapper.createObjectNode().put("op","list")));
        assertEquals("clarify",planner.resolveReferences(plan,memory.snapshot()).path("op").asText());
    }

    @Test void filteredReadUsesTheModelDecisionOnce() {
        when(api.shopCompletion(any(),any(),eq(false))).thenReturn(response("""
            {"op":"lookup","items":[{"name":"Tea"},{"name":"Coffee"}]}
            """));
        when(api.shopCompletion(any(),any(),eq(true))).thenReturn(response("""
            {"op":"low"}
            """));
        assertEquals("low",planner.select(request().put("current","Which goods are below minimum stock?")).path("op").asText());
        verify(api).shopCompletion(any(),any(),eq(true));
    }

    @Test void omittedBillQuantityIsNotAUnitPrice() {
        when(api.shopCompletion(any(),any(),anyBoolean())).thenReturn(response("""
            {"op":"sale","customer":"","items":[{"name":"Tea","qty":1,"unit":"packet"}]}
            """));
        assertEquals("clarify",planner.select(request().put("current","Make a bill for tea")).path("op").asText());
    }

    @Test void fractionalPacksUseLiveStockAndShowRemainder() throws Exception {
        var repo = mock(com.dukaanai.backend.repository.ProductRepository.class);
        var item = mock(com.dukaanai.backend.entity.Product.class);
        when(repo.findByShopIdAndNameIgnoreCase("store","Tea")).thenReturn(java.util.Optional.of(item));
        when(item.getName()).thenReturn("Tea");
        when(item.getUnit()).thenReturn("kg");
        when(item.getQuantity()).thenReturn(new java.math.BigDecimal("1.1"),new java.math.BigDecimal("2"));
        var service = new ShopIntent(repo,null,null,mapper,api);
        var plan = mapper.readTree("""
            {"op":"packs","items":[{"name":"Tea","qty":250,"unit":"g"}]}
            """);
        assertEquals("Tea: 4 full packs of 0.25 kg, 0.1 kg left.",service.read("store",plan));
        assertTrue(service.read("store",plan).contains("8 full packs"));
    }

    @Test void negatedBillWithUnverifiedUnitsCannotCreateDraft() {
        for(String t : new String[]{"hold the bill, only price for two salt packets",
                "Rani का bill hold करो, सिर्फ two salt packets का total बताओ",
                "రాణికి బిల్లు చెయ్యొద్దు రెండు ఉప్పు ప్యాకెట్ల ధర మాత్రమే చెప్పు"}) {
            when(api.shopCompletion(any(),any(),anyBoolean())).thenReturn(response("""
                {"op":"sale","customer":"Rani","items":[{"name":"Salt","qty":2}]}
                """),response("""
                {"op":"legacy"}
                """));
            assertEquals("clarify",planner.select(request().put("current",t)).path("op").asText());
        }
    }

    @Test void verifiesTenderIndependentlyOfProducts() throws Exception {
        var change=mapper.readTree("""
            {"op":"change","items":[{"name":"Tea","qty":2}],"amount":200}
            """);
        assertNull(DraftEvidence.missing(change,"two hundred for two packs of tea"));
        assertNull(DraftEvidence.missing(change,"రెండు టీ ప్యాకెట్లు రెండు వందలు"));
        assertNull(DraftEvidence.missing(change,"दो पैकेट चाय के लिए दो सौ"));
        assertNotNull(DraftEvidence.missing(change,"two packs for a hundred"));
        assertNotNull(DraftEvidence.missing(change,"two hundred for tea"));
        assertNotNull(DraftEvidence.missing(change,"two packs for three hundred"));
    }

    @Test void corruptedTeluguTenderIsNeverGuessed() {
        when(api.shopCompletion(any(),any(),anyBoolean())).thenReturn(response("""
            {"op":"payment","amount":200,"method":"CASH"}
            """));
        for(String t : new String[]{"2 వనులు ఇచ్చారు. చిల్లర ఎంత?", "2 వన్లు ఇచ్చారు. చిల్లర ఎంత?"}) {
            assertEquals("clarify",planner.select(request().put("current",t).put("pending","sale")).path("op").asText());
        }
        verify(api,times(2)).shopCompletion(any(),any(),anyBoolean());
    }

    @Test void unclearTranscriptsAndMixedQuestionsReachTheModelUnmodified() {
        when(api.shopCompletion(any(),any(),anyBoolean())).thenReturn(response("""
            {"op":"clarify","answer":"Please repeat the amount."}
            """));
        for (String text : new String[]{"नमकीन कितने packet हैं?", "250 గ్రాముల బియ్యానికి ఎంత తీసుకోవాలి?",
                "Chawal 375 gram ka price kitna? Add salt.", "3 ఉప్పు packets 1 kg చక్కెరకి 2 వన్లు ఇచ్చారు"}) {
            planner.select(request().put("current",text));
            verify(api).shopCompletion(argThat(messages->messages.at("/1/content").asText().contains(text)),any(),anyBoolean());
        }
    }

    @Test void explicitPriceQueryUsesFastCall() {
        when(api.shopCompletion(any(),any(),eq(false))).thenReturn(response("""
                {"op":"quote","items":[{"name":"Rice","qty":0.75,"unit":"kg"}]}
                """));
        assertEquals("quote",planner.select(request().put("current","पौने किलो चावल का कितना लूँ?")).path("op").asText());
        verify(api).shopCompletion(any(),any(),eq(false));
    }

    @Test void readOnlyLookupPreservesRequestedComputation() {
        when(api.shopCompletion(any(),any(),anyBoolean())).thenReturn(response("""
            {"op":"replenish","items":[{"name":"Tea"}]}
            """),response("""
            {"op":"comparePrice","items":[{"name":"Salt"},{"name":"Tea"}]}
            """));
        assertEquals("replenish",planner.select(request().put("current","How much more tea to reach minimum?")).path("op").asText());
        assertEquals("comparePrice",planner.select(request().put("current","नमक और चाय में कौन महँगा है?")).path("op").asText());
    }

    @Test void narrowedCashSchemaDoesNotChangeOtherRequests() {
        var schema=new ShopToolSchema(mapper);
        var before=schema.format();
        var choices=schema.changeFormat().at("/json_schema/schema/anyOf");
        assertEquals(2,choices.size());
        assertEquals("change",choices.at("/0/properties/op/enum/0").asText());
        assertEquals("clarify",choices.at("/1/properties/op/enum/0").asText());
        assertEquals(before,schema.format());
    }

    @Test void cashQuestionRejectsFabricatedTender() {
        var quote=response("""
            {"op":"change","amount":90,"items":[{"name":"Tea","qty":2}]}
            """);
        when(api.shopCompletion(any(),any(),anyBoolean())).thenReturn(quote);
        var result=planner.select(request().put("current","Two tea packets paid with 80. What do I return?"));
        assertEquals("clarify",result.path("op").asText());
    }

    @Test void adviceFollowupPreservesModelAnswerAndHistory() {
        var input=request().put("current","एक उदाहरण दो");
        input.withArray("history").addArray().add("लेबल क्यों?").add("पहचान");
        when(api.shopCompletion(any(),any(),anyBoolean())).thenReturn(response("""
            {"op":"advice","answer":"List product and price"}
            """));
        assertEquals("List product and price",planner.select(input).path("answer").asText());
        verify(api).shopCompletion(argThat(m->m.at("/1/content").asText().contains("पहचान")),any(),eq(true));
    }

    @Test void singleItemQuoteNamesItsProduct() throws Exception {
        var repo=mock(com.dukaanai.backend.repository.ProductRepository.class);
        var tea=mock(com.dukaanai.backend.entity.Product.class);
        when(tea.getName()).thenReturn("Tea");
        when(tea.getPrice()).thenReturn(java.math.BigDecimal.TEN);
        when(tea.getUnit()).thenReturn("packet");
        when(repo.findByShopIdAndNameIgnoreCase("s","Tea")).thenReturn(java.util.Optional.of(tea));
        var service=new ShopIntent(repo,null,null,mapper,api);
        var quote=mapper.readTree("""
            {"op":"quote","items":[{"name":"Tea","qty":2}]}
            """);
        String answer=service.read("s",quote);
        assertTrue(answer.contains("Tea") && answer.contains("₹20"));
    }

    @Test void missingProviderResponseFailsClosed() {
        assertEquals("unavailable",planner.select(request()).path("op").asText());
        verify(api,times(2)).shopCompletion(any(),any(),anyBoolean());
    }

    @Test void modelReceivesCatalogForQuote() {
        var input=request().put("current","750 gram rice price?");
        input.putArray("catalog").add("Rice");
        when(api.shopCompletion(any(),any(),anyBoolean())).thenReturn(response("""
            {"op":"quote","items":[{"name":"Rice","qty":750,"unit":"g"}]}
            """));
        var plan=planner.select(input);
        assertEquals("Rice",plan.at("/items/0/name").asText());
        assertEquals(750,plan.at("/items/0/qty").asInt());
        assertEquals("quote",plan.path("op").asText());
        verify(api).shopCompletion(argThat(m->m.at("/1/content").asText().contains("Rice")),any(),anyBoolean());
    }

    @Test void implicitLitreAndExplicitHundreds() throws Exception {
        var change=mapper.readTree("""
            {"op":"change","items":[{"name":"Oil","qty":1},{"name":"Rice","qty":0.5}],"amount":500}
            """);
        assertNull(DraftEvidence.missing(change,"లీటరు నూనె అర కిలో బియ్యం కోసం ఐదు వందలు"));
        assertNotNull(DraftEvidence.missing(change,"రెండు లీటరు నూనె అర కిలో బియ్యం కోసం ఐదు వందలు"));
    }

    @Test void modelCannotConfirmWithoutAnActiveDraft() {
        when(api.shopCompletion(any(),any(),anyBoolean())).thenReturn(response("""
            {"op":"confirm"}
            """));
        assertEquals("clarify",planner.select(request()).path("op").asText());
    }

    @Test void twoIndependentQuestionsUseOneDecision() {
        when(api.shopCompletion(any(),any(),anyBoolean())).thenReturn(response("""
            {"op":"pair","first":{"op":"multiply","a":3,"b":4},"second":{"op":"add","a":3,"b":4}}
            """));
        var plan=planner.select(request().put("current","Multiply three by four and also add them."));
        assertEquals("12\n7",planner.read("shop",plan));
        verify(api).shopCompletion(any(),any(),anyBoolean());
    }

    @Test void pairRejectsActionsAndNestedPlans() {
        when(api.shopCompletion(any(),any(),anyBoolean())).thenReturn(response("""
            {"op":"pair","first":{"op":"list"},"second":{"op":"cancel"}}
            """),response("""
            {"op":"pair","first":{"op":"list"},"second":{"op":"pair"}}
            """));
        assertEquals("unavailable",planner.select(request()).path("op").asText());
    }

    @Test void recoveryRejectsWritesAndIsolatesCredentialsAndHistory() {
        var calls=new java.util.ArrayList<String>();
        var builder=org.springframework.web.client.RestClient.builder().requestInterceptor((req,body,execution)->{
            calls.add(req.getURI().getHost());
            assertEquals(calls.size()==1?"Bearer g":"Bearer m",req.getHeaders().getFirst("Authorization"));
            assertFalse(mapper.readTree(body).toString().contains("private-marker"));
            var json=mapper.createObjectNode();
            json.putArray("choices").addObject().put("finish_reason","stop").putObject("message")
                    .put("content",calls.size()==1?"{\"op\":\"cancel\"}":"{\"op\":\"lookup\",\"items\":[{\"name\":\"Tea\"}]}");
            var res=new org.springframework.mock.http.client.MockClientHttpResponse(
                    mapper.writeValueAsBytes(json),org.springframework.http.HttpStatus.OK);
            res.getHeaders().setContentType(org.springframework.http.MediaType.APPLICATION_JSON);
            return res;
        });
        planner.setRecovery(new ReadPlanRecovery(mapper,builder,"g","m","test"));
        when(api.shopCompletion(any(),any(),anyBoolean())).thenThrow(new ResourceAccessException("offline"));
        var input=request();
        input.putArray("catalog").add("private-marker");
        input.withArray("history").add("private-marker");
        assertEquals("lookup",planner.select(input).path("op").asText());
        assertEquals("unavailable",planner.select(input.put("pending","sale")).path("op").asText());
        assertEquals(java.util.List.of("api.groq.com","generativelanguage.googleapis.com"),calls);
    }

    @Test void politeStockRequestWithSellingPriceIsNotAQuote() {
        when(api.shopCompletion(any(),any(),anyBoolean())).thenReturn(response("""
                {"op":"restock","items":[{"name":"Sugar","qty":10,"unit":"kg"}],"selling":true,"price":100}
                """));
        var input=request().put("current","Can we add a 10 kg sugar to the inventory with a selling price of ₹100 per kg?");
        input.putArray("catalog").add("Rice");
        assertEquals("restock",planner.select(input).path("op").asText());
        verify(api).shopCompletion(any(),any(),anyBoolean());
    }

    @Test void invalidStreamedPaymentRequiresValidatedReplan() {
        var repo=mock(com.dukaanai.backend.repository.ProductRepository.class);
        var service=new ShopIntent(repo,null,null,mapper,api);
        when(api.streamShop(any(),isNull(),any())).thenReturn(response("""
            {"op":"payment","method":"UPI","amount":100,"due":50,"confirm":true}
            """));
        when(api.shopCompletion(any(),any(),eq(true))).thenReturn(response("""
            {"op":"payment","method":"UPI","amount":100,"due":50}
            """));
        var result=service.plan("test","100 by UPI, 50 later","en",new ShopIntent.Memory().snapshot(),
                "{\"kind\":\"sale\",\"total\":150}",text->fail("No transaction previews"));
        assertEquals("UPI",result.path("method").asText());
        assertEquals(100,result.path("amount").asInt());
        assertEquals(50,result.path("due").asInt());
        assertFalse(result.has("confirm"));
        verify(api).shopCompletion(any(),any(),eq(true));
    }

    @Test void freshSocketUsesFastConstrainedPlanWithoutExtraReasoning() {
        var repo=mock(com.dukaanai.backend.repository.ProductRepository.class);
        var service=new ShopIntent(repo,null,null,mapper,api);
        when(api.streamShop(any(),argThat(format->format!=null && format.at("/json_schema/strict").asBoolean()),any()))
                .thenReturn(response("""
                    {"op":"sale","customer":"","items":[{"name":"Rice","qty":2,"unit":"kg"}]}
                    """));
        var result=service.plan("test","Prepare a sale draft for 2 kg rice. Do not save yet.",
                "en",new ShopIntent.Memory().snapshot(),"none",text->fail("No transaction previews"));
        assertEquals("sale",result.path("op").asText());
        verify(api,never()).shopCompletion(any(),any(),anyBoolean());
    }
}
