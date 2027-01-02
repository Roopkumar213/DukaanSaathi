package com.dukaanai.backend.service;

import java.math.BigDecimal;
import java.math.RoundingMode;

final class BillMath {
    private BillMath() {}
    static BigDecimal line(BigDecimal price, BigDecimal quantity) {
        var amount=price.multiply(quantity);
        return amount.scale()>2?amount.setScale(2,RoundingMode.HALF_UP):amount;
    }
}
