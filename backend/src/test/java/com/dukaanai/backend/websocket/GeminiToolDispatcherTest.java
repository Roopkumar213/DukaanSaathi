package com.dukaanai.backend.websocket;

import com.dukaanai.backend.dto.ProductDtos.ProductDto;
import com.dukaanai.backend.service.VoiceBusinessTools;
import com.dukaanai.backend.service.VoiceBusinessTools.ToolExecutionResult;
import com.dukaanai.backend.websocket.GeminiToolDispatcher.DispatchResult;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ObjectNode;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.math.BigDecimal;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
class GeminiToolDispatcherTest {

    @Mock
    private VoiceBusinessTools voiceBusinessTools;

    private final ObjectMapper objectMapper = new ObjectMapper();
    private GeminiToolDispatcher dispatcher;

    @BeforeEach
    void setUp() {
        dispatcher = new GeminiToolDispatcher(voiceBusinessTools, objectMapper);
    }

    @Test
    void dispatchesSearchProductsAndReturnsMatchingProducts() throws Exception {
        ProductDto rice = ProductDto.builder()
                .id("prod-1")
                .name("Rice")
                .category("Grains")
                .quantity(new BigDecimal("25.00"))
                .unit("kg")
                .price(new BigDecimal("170.00"))
                .status("AVAILABLE")
                .build();

        when(voiceBusinessTools.searchProducts("shop-A", "rice"))
                .thenReturn(ToolExecutionResult.builder()
                        .success(true)
                        .toolName("search_products")
                        .message("Found 1 product(s) matching 'rice'.")
                        .data(List.of(rice))
                        .build());

        JsonNode toolCall = objectMapper.readTree("""
                {
                  "functionCalls": [
                    { "id": "call-1", "name": "searchProducts", "args": { "query": "rice" } }
                  ]
                }
                """);

        DispatchResult result = dispatcher.dispatchToolCalls("shop-A", "user-1", toolCall, "search rice");
        JsonNode fnResp = result.getGeminiToolResponse().path("toolResponse").path("functionResponses").get(0);

        assertEquals("call-1", fnResp.path("id").asText());
        assertEquals("searchProducts", fnResp.path("name").asText());
        assertTrue(fnResp.path("response").path("success").asBoolean());
        assertEquals(1, fnResp.path("response").path("products").size());
        assertEquals("prod-1", fnResp.path("response").path("products").get(0).path("productId").asText());
        assertEquals("Rice", fnResp.path("response").path("products").get(0).path("productName").asText());
        assertEquals("kg", fnResp.path("response").path("products").get(0).path("unit").asText());
    }

    @Test
    void dispatchesCheckInventoryAndPriceWithShopIsolation() throws Exception {
        when(voiceBusinessTools.checkInventoryAndPrice("shop-auth", "Rice"))
                .thenReturn(ToolExecutionResult.builder()
                        .success(true)
                        .toolName("check_inventory")
                        .message("You have 25 kg of Rice in stock, priced at ₹170/kg.")
                        .data(Map.of(
                                "productId", "prod-1",
                                "productName", "Rice",
                                "stockQuantity", new BigDecimal("25"),
                                "unit", "kg",
                                "unitPrice", new BigDecimal("170"),
                                "isLowStock", false
                        ))
                        .build());

        // Even if model tries to inject another shopId in args, dispatcher must ignore it
        JsonNode toolCall = objectMapper.readTree("""
                {
                  "functionCalls": [
                    {
                      "id": "call-inv-1",
                      "name": "checkInventoryAndPrice",
                      "args": { "productName": "Rice", "shopId": "shop-evil" }
                    }
                  ]
                }
                """);

        DispatchResult result = dispatcher.dispatchToolCalls("shop-auth", "user-1", toolCall, "How much rice?");
        verify(voiceBusinessTools).checkInventoryAndPrice("shop-auth", "Rice");
        verify(voiceBusinessTools, never()).checkInventoryAndPrice(eq("shop-evil"), anyString());

        JsonNode resp = result.getGeminiToolResponse().path("toolResponse").path("functionResponses").get(0).path("response");
        assertTrue(resp.path("success").asBoolean());
        assertEquals("Rice", resp.path("productName").asText());
        assertEquals(25, resp.path("availableStock").asInt());
        assertEquals("kg", resp.path("unit").asText());
        assertEquals(170, resp.path("unitPrice").asInt());
    }

    @Test
    void dispatchesSearchCustomerAndLedger() throws Exception {
        when(voiceBusinessTools.searchCustomerAndLedger("shop-1", "Ramesh"))
                .thenReturn(ToolExecutionResult.builder()
                        .success(true)
                        .toolName("search_customer")
                        .message("Ramesh currently owes you ₹240 on their Khata ledger.")
                        .data(Map.of(
                                "customerId", "cust-1",
                                "customerName", "Ramesh",
                                "phone", "9876543210",
                                "outstandingBalance", new BigDecimal("240.00")
                        ))
                        .build());

        JsonNode toolCall = objectMapper.readTree("""
                {
                  "functionCalls": [
                    { "id": "call-cust-1", "name": "searchCustomerAndLedger", "args": { "customerName": "Ramesh" } }
                  ]
                }
                """);

        DispatchResult result = dispatcher.dispatchToolCalls("shop-1", "user-1", toolCall, null);
        JsonNode resp = result.getGeminiToolResponse().path("toolResponse").path("functionResponses").get(0).path("response");
        assertEquals("Ramesh", resp.path("customerName").asText());
        assertEquals(240.00, resp.path("outstandingBalance").asDouble(), 0.01);
    }

    @Test
    void dispatchesCalculateSaleMapsProductNameAndEmitsConfirmationCard() throws Exception {
        Map<String, Object> draftData = Map.of(
                "draftId", "draft-123",
                "customerName", "Ramesh",
                "items", List.of(Map.of("productName", "Rice", "quantity", 2, "unitPrice", 170, "subtotal", 340)),
                "totalAmount", new BigDecimal("340.00"),
                "amountPaid", new BigDecimal("340.00"),
                "amountCredit", BigDecimal.ZERO,
                "paymentMode", "CASH",
                "verificationStatus", "CLAIMED_PENDING_MERCHANT_CHECK"
        );

        when(voiceBusinessTools.calculateSale(eq("shop-1"), eq("Ramesh"), anyList(), eq("CASH"), eq(new BigDecimal("340")), anyString()))
                .thenReturn(ToolExecutionResult.builder()
                        .success(true)
                        .toolName("calculate_sale")
                        .message("Ramesh ki 2 kg Rice, Total bill is ₹340.00. Please confirm to record the sale.")
                        .data(draftData)
                        .build());

        JsonNode toolCall = objectMapper.readTree("""
                {
                  "functionCalls": [
                    {
                      "id": "call-calc-1",
                      "name": "calculateSale",
                      "args": {
                        "customerName": "Ramesh",
                        "paymentMode": "CASH", "claimedAmount": 340,
                        "items": [ { "productName": "Rice", "quantity": 2, "unit": "kg" } ]
                      }
                    }
                  ]
                }
                """);

        DispatchResult result = dispatcher.dispatchToolCalls("shop-1", "user-1", toolCall, "Sell 2 kg rice to Ramesh");

        @SuppressWarnings("unchecked")
        ArgumentCaptor<List<Map<String, Object>>> itemsCaptor = ArgumentCaptor.forClass(List.class);
        verify(voiceBusinessTools).calculateSale(eq("shop-1"), eq("Ramesh"), itemsCaptor.capture(), eq("CASH"), eq(new BigDecimal("340")), eq("Sell 2 kg rice to Ramesh"));
        assertEquals("kg", itemsCaptor.getValue().get(0).get("unit"));
        assertEquals("Rice", itemsCaptor.getValue().get(0).get("name"));
        assertEquals(0, new BigDecimal("2").compareTo((BigDecimal) itemsCaptor.getValue().get(0).get("quantity")));

        JsonNode resp = result.getGeminiToolResponse().path("toolResponse").path("functionResponses").get(0).path("response");
        assertTrue(resp.path("success").asBoolean());
        assertTrue(resp.path("confirmationRequired").asBoolean());
        assertEquals("draft-123", resp.path("draftId").asText());
        assertEquals(340.00, resp.path("totalAmount").asDouble(), 0.01);

        assertEquals(2, result.getFrontendEvents().size());
        assertEquals("CONFIRMATION_REQUIRED", result.getFrontendEvents().get(0).path("state").asText());
        ObjectNode cardEvent = result.getFrontendEvents().get(1);
        assertEquals("confirmation_card", cardEvent.path("type").asText());
        assertEquals("draft-123", cardEvent.path("data").path("draftId").asText());
    }

    @Test
    void dispatchesFinalizeSaleAndEmitsSaleFinalizedEvent() throws Exception {
        when(voiceBusinessTools.finalizeSale("shop-1", "user-1", "draft-123"))
                .thenReturn(ToolExecutionResult.builder()
                        .success(true)
                        .toolName("finalize_sale")
                        .message("Sale recorded successfully for ₹340.00.")
                        .data(Map.of(
                                "saleId", "sale-999",
                                "totalAmount", new BigDecimal("340.00"),
                                "customerName", "Ramesh",
                                "amountPaid", new BigDecimal("340.00"),
                                "amountCredit", BigDecimal.ZERO,
                                "paymentMode", "CASH",
                                "paymentStatus", "PAID",
                                "transactionStatus", "CONFIRMED"
                        ))
                        .build());

        JsonNode toolCall = objectMapper.readTree("""
                {
                  "functionCalls": [
                    { "id": "call-fin-1", "name": "finalizeSale", "args": { "draftId": "draft-123" } }
                  ]
                }
                """);

        DispatchResult result = dispatcher.dispatchToolCalls("shop-1", "user-1", toolCall, "Yes confirm");
        JsonNode resp = result.getGeminiToolResponse().path("toolResponse").path("functionResponses").get(0).path("response");
        assertTrue(resp.path("success").asBoolean());
        assertEquals("sale-999", resp.path("saleId").asText());
        assertEquals("PAID", resp.path("paymentStatus").asText());
        assertEquals("CONFIRMED", resp.path("transactionStatus").asText());
        assertEquals(340.00, resp.path("finalAmount").asDouble(), 0.01);

        assertEquals(1, result.getFrontendEvents().size());
        assertEquals("sale_finalized", result.getFrontendEvents().get(0).path("type").asText());
    }

    @Test
    void dispatchesQuerySalesSummary() throws Exception {
        when(voiceBusinessTools.querySalesSummary("shop-1", "today"))
                .thenReturn(ToolExecutionResult.builder()
                        .success(true)
                        .toolName("query_sales")
                        .message("Today you recorded 3 sale(s) totaling ₹850.00.")
                        .data(Map.of(
                                "period", "today",
                                "totalSales", new BigDecimal("850.00"),
                                "receivedSales", new BigDecimal("700.00"),
                                "creditSales", new BigDecimal("150.00"),
                                "transactionCount", 3L
                        ))
                        .build());

        JsonNode toolCall = objectMapper.readTree("""
                {
                  "functionCalls": [
                    { "id": "call-sum-1", "name": "querySalesSummary", "args": { "period": "today" } }
                  ]
                }
                """);

        DispatchResult result = dispatcher.dispatchToolCalls("shop-1", "user-1", toolCall, null);
        JsonNode resp = result.getGeminiToolResponse().path("toolResponse").path("functionResponses").get(0).path("response");
        assertTrue(resp.path("success").asBoolean());
        assertEquals("today", resp.path("period").asText());
        assertEquals(3L, resp.path("transactionCount").asLong());
        assertEquals(850.00, resp.path("totalSales").asDouble(), 0.01);
    }

    @Test
    void rejectsUnknownFunctionNameGracefully() throws Exception {
        JsonNode toolCall = objectMapper.readTree("""
                {
                  "functionCalls": [
                    { "id": "call-bad-1", "name": "dropAllTables", "args": {} }
                  ]
                }
                """);

        DispatchResult result = dispatcher.dispatchToolCalls("shop-1", "user-1", toolCall, null);
        JsonNode fnResp = result.getGeminiToolResponse().path("toolResponse").path("functionResponses").get(0);
        assertEquals("call-bad-1", fnResp.path("id").asText());
        assertEquals("dropAllTables", fnResp.path("name").asText());
        assertFalse(fnResp.path("response").path("success").asBoolean());
        assertEquals("UNKNOWN_FUNCTION", fnResp.path("response").path("errorCode").asText());
        assertEquals("error", result.getFrontendEvents().get(0).path("type").asText());
        verifyNoInteractions(voiceBusinessTools);
    }

    @Test
    void incompleteSaleInputsRequireClarificationBeforeDrafting() throws Exception {
        JsonNode calls = objectMapper.readTree("""
            {"functionCalls":[
              {"id":"a","name":"calculateSale","args":{"customerName":"Ramesh","paymentMode":"KHATA",
                "items":[{"productName":"Rice","quantity":1}]}},
              {"id":"b","name":"calculateSale","args":{"customerName":"Ramesh","paymentMode":"CASH",
                "items":[{"productName":"Rice","quantity":1,"unit":"kg"}]}},
              {"id":"c","name":"calculateSale","args":{"customerName":"Ramesh","claimedAmount":170,
                "items":[{"productName":"Rice","quantity":1,"unit":"kg"}]}}
            ]}
            """);
        JsonNode responses = dispatcher.dispatchToolCalls("shop-1", "user-1", calls, null)
                .getGeminiToolResponse().path("toolResponse").path("functionResponses");
        assertEquals("CLARIFY_ITEM", responses.path(0).path("response").path("errorCode").asText());
        assertEquals("CLARIFY_PAYMENT", responses.path(1).path("response").path("errorCode").asText());
        assertEquals("CLARIFY_PAYMENT", responses.path(2).path("response").path("errorCode").asText());
        verifyNoInteractions(voiceBusinessTools);
    }

    @Test
    void handlesMalformedAndMissingArgumentsWithoutCallingBusinessTools() throws Exception {
        JsonNode toolCall = objectMapper.readTree("""
                {
                  "functionCalls": [
                    { "id": "c1", "name": "checkInventoryAndPrice", "args": { "productName": 123 } },
                    { "id": "c2", "name": "calculateSale", "args": { "items": [ { "productName": "Rice", "quantity": -5 } ] } },
                    { "id": "c3", "name": "finalizeSale", "args": {} }
                  ]
                }
                """);

        DispatchResult result = dispatcher.dispatchToolCalls("shop-1", "user-1", toolCall, null);
        JsonNode responses = result.getGeminiToolResponse().path("toolResponse").path("functionResponses");
        assertEquals(3, responses.size());
        assertEquals("INVALID_ARGUMENT_TYPE", responses.get(0).path("response").path("errorCode").asText());
        assertEquals("INVALID_QUANTITY", responses.get(1).path("response").path("errorCode").asText());
        assertEquals("MISSING_ARGUMENT", responses.get(2).path("response").path("errorCode").asText());
        verifyNoInteractions(voiceBusinessTools);
    }

    @Test
    void handlesMultipleToolCallsInSingleMessagePreservingAllIds() throws Exception {
        when(voiceBusinessTools.checkInventoryAndPrice("shop-1", "Rice"))
                .thenReturn(ToolExecutionResult.builder()
                        .success(true)
                        .toolName("check_inventory")
                        .message("Rice OK")
                        .data(Map.of("productId", "p1", "productName", "Rice", "stockQuantity", 10, "unit", "kg", "unitPrice", 100, "isLowStock", false))
                        .build());
        when(voiceBusinessTools.searchCustomerAndLedger("shop-1", "Ramesh"))
                .thenReturn(ToolExecutionResult.builder()
                        .success(true)
                        .toolName("search_customer")
                        .message("Ramesh OK")
                        .data(Map.of("customerId", "c1", "customerName", "Ramesh", "outstandingBalance", 50))
                        .build());

        JsonNode toolCall = objectMapper.readTree("""
                {
                  "functionCalls": [
                    { "id": "multi-1", "name": "checkInventoryAndPrice", "args": { "productName": "Rice" } },
                    { "id": "multi-2", "name": "searchCustomerAndLedger", "args": { "customerName": "Ramesh" } }
                  ]
                }
                """);

        DispatchResult result = dispatcher.dispatchToolCalls("shop-1", "user-1", toolCall, null);
        JsonNode responses = result.getGeminiToolResponse().path("toolResponse").path("functionResponses");
        assertEquals(2, responses.size());
        assertEquals("multi-1", responses.get(0).path("id").asText());
        assertEquals("checkInventoryAndPrice", responses.get(0).path("name").asText());
        assertEquals("multi-2", responses.get(1).path("id").asText());
        assertEquals("searchCustomerAndLedger", responses.get(1).path("name").asText());
    }
}
