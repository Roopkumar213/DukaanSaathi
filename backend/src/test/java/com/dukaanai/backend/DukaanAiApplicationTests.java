package com.dukaanai.backend;

import com.dukaanai.backend.dto.AuthDtos.*;
import com.dukaanai.backend.dto.ProductDtos.*;
import com.dukaanai.backend.dto.SaleDtos.*;
import com.dukaanai.backend.dto.CustomerDtos.*;
import com.dukaanai.backend.dto.AiDtos.*;
import com.dukaanai.backend.service.*;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;

import java.math.BigDecimal;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

@MongoIntegrationTest
class DukaanAiApplicationTests {

    @Autowired
    private AuthService authService;

    @Autowired
    private InventoryService inventoryService;

    @Autowired
    private SaleService saleService;

    @Autowired
    private CustomerKhataService customerKhataService;

    @Autowired
    private AIService aiService;

    @Autowired
    private AiQueryService aiQueryService;

    @Test
    void testCompleteKiranaBusinessFlow() {
        // 1. Register Shopkeeper
        String uniqueEmail = "test_" + System.currentTimeMillis() + "@dukaan.com";
        RegisterRequest regReq = RegisterRequest.builder()
                .email(uniqueEmail)
                .password("password123")
                .fullName("Test Kirana Owner")
                .phone("9999988888")
                .shopName("Test Super Kirana")
                .shopAddress("Market Square")
                .build();

        AuthResponse auth = authService.register(regReq);
        assertNotNull(auth.getToken());
        assertNotNull(auth.getShopId());
        String shopId = auth.getShopId();

        // 2. Add Products: Rice 25 kg @ Rs 60/kg
        ProductDto rice = inventoryService.createProduct(shopId, ProductRequest.builder()
                .name("Rice")
                .category("Grains")
                .quantity(new BigDecimal("25.00"))
                .unit("kg")
                .price(new BigDecimal("60.00"))
                .minStock(new BigDecimal("5.00"))
                .build());
        assertEquals(0, new BigDecimal("25.00").compareTo(rice.getQuantity()));

        // 3. Test AI NLP Parsing: "Ramesh ki 2 kilo rice icha 340 rupees, 300 paid"
        NaturalSaleParseResponse parsed = aiService.parseNaturalSale("Ramesh ki 2 kilo rice icha 340 rupees, 300 paid");
        assertNotNull(parsed);
        assertEquals("Ramesh", parsed.getCustomerName());
        assertTrue(parsed.getItems().size() > 0);
        assertEquals("Rice", parsed.getItems().get(0).getName());
        assertEquals(0, new BigDecimal("2").compareTo(parsed.getItems().get(0).getQuantity()));

        // 4. Create Authoritative Sale:
        // Ramesh buys 2 kg Rice @ 60 = 120 total.
        // Customer pays 100, 20 outstanding on credit.
        CreateSaleRequest saleReq = CreateSaleRequest.builder()
                .draftId(java.util.UUID.randomUUID())
                .customerName("Ramesh")
                .customerPhone("9876543210")
                .items(List.of(
                        SaleItemRequest.builder()
                                .productId(rice.getId())
                                .productName("Rice")
                                .quantity(new BigDecimal("2.00"))
                                .unit("kg")
                                .unitPrice(new BigDecimal("60.00"))
                                .build()
                ))
                .receivedAmount(new BigDecimal("100.00"))
                .paymentMode("CASH")
                .rawInput("Ramesh bought 2kg rice for 120, paid 100")
                .build();

        SaleResponse saleRes = saleService.createSale(shopId, saleReq);
        assertEquals(0, new BigDecimal("120.00").compareTo(saleRes.getTotalAmount()));
        assertEquals(0, new BigDecimal("100.00").compareTo(saleRes.getReceivedAmount()));
        assertEquals(0, new BigDecimal("20.00").compareTo(saleRes.getOutstandingAmount()));
        assertEquals("PARTIAL", saleRes.getStatus());

        assertEquals(saleRes.getId(),saleService.createSale(shopId,saleReq).getId());
        SaleResponse stored = saleService.getSaleById(shopId, saleRes.getId());
        assertEquals(saleRes.getId(), saleService.getSales(shopId, "today", null).getFirst().getId());
        assertThrows(IllegalArgumentException.class, () -> saleService.getSaleById("different-shop", saleRes.getId()));
        assertEquals(rice.getId(), stored.getItems().getFirst().getProductId());
        assertNotNull(stored.getItems().getFirst().getId());
        assertEquals(1, customerKhataService.searchCustomers(shopId, "ram").size());
        assertEquals(1, customerKhataService.searchCustomers(shopId, "98765").size());
        assertTrue(customerKhataService.searchCustomers(shopId, ".*").isEmpty());
        SaleSummaryDto totals = saleService.getSummary(shopId);
        assertEquals(1, totals.getTransactionCount());
        assertEquals(0, new BigDecimal("120").compareTo(totals.getTotalSales()));
        assertEquals(0, new BigDecimal("20").compareTo(totals.getCreditSales()));

        // 5. Verify Stock was deducted (25 -> 23 kg)
        List<ProductDto> products = inventoryService.getProducts(shopId);
        ProductDto updatedRice = products.stream().filter(p -> p.getName().equalsIgnoreCase("Rice")).findFirst().orElseThrow();
        assertEquals(0, new BigDecimal("23.00").compareTo(updatedRice.getQuantity()));

        // 6. Verify Customer Khata balance (Ramesh owes Rs 20)
        List<CustomerDto> debtors = customerKhataService.getCustomers(shopId, true);
        CustomerDto ramesh = debtors.stream().filter(c -> c.getName().equalsIgnoreCase("Ramesh")).findFirst().orElseThrow();
        assertEquals(0, new BigDecimal("20.00").compareTo(ramesh.getBalance()));

        // 7. Verify Insufficient Stock Check (Attempt to buy 50 kg when only 23 kg available)
        assertThrows(IllegalArgumentException.class, () -> {
            saleService.createSale(shopId, CreateSaleRequest.builder()
                    .customerName("Suresh")
                    .items(List.of(
                            SaleItemRequest.builder()
                                    .productName("Rice")
                                    .quantity(new BigDecimal("50.00"))
                                    .unit("kg")
                                    .unitPrice(new BigDecimal("60.00"))
                                    .build()
                    ))
                    .receivedAmount(new BigDecimal("3000.00"))
                    .build());
        });

        assertTrue(customerKhataService.searchCustomers(shopId, "Suresh").isEmpty());

        // 8. Record Khata repayment of Rs 20
        CustomerDto clearRamesh = customerKhataService.recordPayment(shopId, ramesh.getId(), PaymentRecordRequest.builder()
                .amount(new BigDecimal("20.00"))
                .paymentMode("UPI")
                .note("Repaid via PhonePe")
                .build());
        assertEquals(0, BigDecimal.ZERO.compareTo(clearRamesh.getBalance()));

        var ledger = customerKhataService.getCustomerDetail(shopId, ramesh.getId());
        assertEquals(2, ledger.getTransactions().size());
        assertTrue(ledger.getTransactions().stream().anyMatch(tx -> "DEBIT".equals(tx.getType())
                && tx.getBalanceAfter().signum() == 0));
        assertTrue(aiQueryService.executeQuery(shopId, "What is the total outstanding balance in Khata?")
                .getReply().contains("Rs 0"));
        assertEquals(20, saleService.getSummary(shopId).getCreditSales().intValueExact());
        assertThrows(IllegalArgumentException.class, () -> customerKhataService.recordPayment(shopId, ramesh.getId(),
                PaymentRecordRequest.builder().amount(BigDecimal.ONE).paymentMode("CASH").build()));
        assertThrows(IllegalArgumentException.class, () -> inventoryService.adjustStock(shopId, updatedRice.getId(),
                com.dukaanai.backend.dto.ProductDtos.StockAdjustmentRequest.builder()
                        .quantityDelta(BigDecimal.ONE.negate()).type("IN").build()));
        // 9. Verify AI Query Service: "How much rice is left?"
        AiQueryResponse aiStock = aiQueryService.executeQuery(shopId, "How much rice is left?");
        assertNotNull(aiStock.getReply());
        assertTrue(aiStock.getReply().contains("23"));
    }

    @Test
    void failedSaleRollsBackEarlierLinesAndNewCustomer() {
        String shopId = authService.register(RegisterRequest.builder()
                .email(java.util.UUID.randomUUID() + "@example.org")
                .fullName("Mongo Test").password("password123").shopName("Rollback Shop").build()).getShopId();
        inventoryService.createProduct(shopId, ProductRequest.builder().name("Oil")
                .quantity(new BigDecimal("2.50")).minStock(new BigDecimal("10.00"))
                .unit("L").price(new BigDecimal("10.25")).build());
        assertEquals(1, inventoryService.getLowStock(shopId).size());
        assertThrows(IllegalArgumentException.class, () -> saleService.createSale(shopId,
                CreateSaleRequest.builder().customerName("Rollback Customer")
                        .items(List.of(
                                SaleItemRequest.builder().productName("Oil").quantity(BigDecimal.ONE).build(),
                                SaleItemRequest.builder().productName("Oil").quantity(BigDecimal.TEN).build()))
                        .build()));
        assertEquals(0, new BigDecimal("2.50").compareTo(inventoryService.getProducts(shopId).getFirst().getQuantity()));
        assertTrue(customerKhataService.getCustomers(shopId, false).isEmpty());
        assertEquals(0, saleService.getSummary(shopId).getTransactionCount());
    }
}
