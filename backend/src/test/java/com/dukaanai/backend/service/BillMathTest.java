package com.dukaanai.backend.service;

import java.math.BigDecimal;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.assertEquals;

class BillMathTest {
    @Test void halfPaiseRoundsAtLineBoundary() {
        assertEquals(new BigDecimal("0.51"),BillMath.line(new BigDecimal("1.01"),new BigDecimal("0.5")));
    }
}
