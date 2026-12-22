package com.dukaanai.backend.service;

import com.dukaanai.backend.service.impl.MockAIService;
import org.junit.jupiter.api.Test;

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
}
