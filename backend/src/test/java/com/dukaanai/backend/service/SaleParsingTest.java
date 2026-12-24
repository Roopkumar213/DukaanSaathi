package com.dukaanai.backend.service;

import com.dukaanai.backend.service.impl.MockAIService;
import org.junit.jupiter.api.Test;
import com.dukaanai.backend.dto.AiDtos.*;
import com.dukaanai.backend.dto.ProductDtos.ProductDto;
import java.math.BigDecimal;
import java.util.List;
import static org.mockito.Mockito.*;

import static org.junit.jupiter.api.Assertions.*;

class SaleParsingTest {
    private final MockAIService parser = new MockAIService();

    @Test
    void unknownFieldsRequireReview() {
        var empty = parser.parseNaturalSale("record a sale");
        assertTrue(empty.getItems().isEmpty());
        assertNull(empty.getCustomerName());
        var draft = parser.parseNaturalSale("Dev ki 50 kg flour");
        assertEquals("Flour", draft.getItems().getFirst().getName());
        assertNull(draft.getAmountPaid());
        assertNull(draft.getTotalAmount());
        assertNull(draft.getPaymentMode());
    }

    @Test
    void distinguishesPartialPaymentsFromTotals() {
        var draft = parser.parseNaturalSale("Dev ki 2 kg flour 340 rupees, 300 paid cash");
        assertEquals("40", draft.getAmountCredit().toPlainString());
        assertNull(parser.parseNaturalSale("paid ₹300").getTotalAmount());
    }

    @Test
    void missingPaymentOnlyMeansZeroForExplicitKhata() {
        var inventory = mock(InventoryService.class);
        var ai = mock(AIService.class);
        var service = new AiQueryService(inventory, null, null, ai, null);
        var rice = ProductDto.builder().name("Rice").unit("kg").quantity(BigDecimal.TEN)
                .price(BigDecimal.valueOf(60)).build();
        when(inventory.assistantMatches("shop", "Rice")).thenReturn(List.of(rice));
        var item = ParsedSaleItem.builder().name("Rice").unit("kg").quantity(BigDecimal.ONE).build();
        var draft = NaturalSaleParseResponse.builder().items(List.of(item))
                .customerName("Dev").paymentMode("CASH").build();
        when(ai.parseNaturalSale(anyString())).thenReturn(draft);
        assertThrows(IllegalArgumentException.class, () -> service.parseSale("shop", "Dev 1 kg rice cash"));
        draft.setPaymentMode("KHATA");
        var credit = service.parseSale("shop", "Dev 1 kg rice on credit");
        assertEquals(BigDecimal.ZERO, credit.getAmountPaid());
        assertEquals(rice.getPrice(), credit.getAmountCredit());
    }
}
