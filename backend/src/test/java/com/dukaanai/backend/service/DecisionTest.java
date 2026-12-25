package com.dukaanai.backend.service;

import com.dukaanai.backend.entity.Payment;
import com.dukaanai.backend.entity.Sale;
import com.dukaanai.backend.entity.Product;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.Test;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;
import java.util.Map;
import static org.junit.jupiter.api.Assertions.*;
import static java.math.BigDecimal.*;

class DecisionTest {
    private static PurchasePlanner.Line item(String name,int stock,int rate,int pack,int cost,int shelf) {
        var product=Product.builder().id(name).name(name).quantity(valueOf(stock)).minStock(ONE).unit("kg").build();
        var supply=new PurchasePlanner.Supply(name,"kg",valueOf(cost),valueOf(pack),2,shelf,"Shop");
        return PurchasePlanner.candidate(product,supply,valueOf(rate),false,ZERO);
    }

    @Test void everyBudgetRespectsWholePacksAndCost() {
        var rice=item("Rice",3,2,5,250,0);
        var oil=item("Oil",2,1,1,120,0);
        assertTrue(rice.late());
        for(int n=0;n<=1200;n+=10) {
            var plan=PurchasePlanner.allocate(valueOf(n),2,List.of(rice,oil),Map.of());
            assertTrue(plan.spent().compareTo(valueOf(n))<=0);
            assertEquals(plan.spent(),plan.lines().stream().map(PurchasePlanner.Line::spend).reduce(ZERO,BigDecimal::add));
            for(var l:plan.lines()) {
                assertEquals(l.spend(),valueOf(l.buy()).multiply(l.supply().cost()));
                assertTrue(l.buy()<=l.target());
            }
            if(n==500) assertEquals(valueOf(490),plan.spent());
            if(n>=860) assertEquals(valueOf(860),plan.spent());
        }
    }

    @Test void pendingStockShelfLifeAndMissingDataLimitOrders() {
        var rice=item("Rice",3,2,5,250,0);
        var milk=item("Milk",2,1,1,10,2);
        var salt=item("Salt",0,0,1,5,0);
        var fresh=PurchasePlanner.candidate(Product.builder().id("new").build(),rice.supply(),ONE,true,ZERO);
        var unknown=PurchasePlanner.candidate(Product.builder().id("unknown").build(),null,ONE,false,ZERO);
        var plan=PurchasePlanner.allocate(valueOf(5000),7,List.of(rice,milk,salt,fresh,unknown),Map.of("Rice",valueOf(30)));
        assertEquals(valueOf(20),plan.spent());
        assertEquals("Milk",plan.lines().getFirst().id());
        assertTrue(plan.lines().getFirst().warning().contains("shelf"));
    }

    @Test void closeCountsCheckoutAndRepaymentsOnceAndSeparatesAmbiguousReceipts() {
        var cash=Sale.builder().id("cash").receivedAmount(valueOf(1000)).outstandingAmount(valueOf(300)).build();
        var a=Sale.builder().id("a").receivedAmount(valueOf(150)).paymentMode("UPI").build();
        var b=Sale.builder().id("b").receivedAmount(valueOf(150)).paymentMode("UPI").build();
        var payments=List.of(Payment.builder().saleId("cash").amount(valueOf(1000)).build(),
                Payment.builder().customerId("customer").amount(valueOf(200)).build(),
                Payment.builder().saleId("a").paymentMode("UPI").amount(valueOf(150)).build(),
                Payment.builder().saleId("b").paymentMode("UPI").amount(valueOf(150)).build(),
                Payment.builder().paymentMode("UPI").amount(valueOf(150)).verificationStatus("VERIFIED").providerTransactionId("u").build());
        var summary=DailyClose.reconcile(LocalDate.now(),List.of(cash,a,b),payments);
        assertEquals(valueOf(1200),summary.cashSales().add(summary.repayments()));
        assertEquals(valueOf(300),summary.credit());
        assertEquals(1,summary.unlinked().size());
        assertEquals(2,summary.claims().size());
        assertFalse(summary.claims().stream().anyMatch(DailyClose.Claim::matched));
        assertTrue(summary.issues().isEmpty());
    }

    @Test void onlyVerifiedConsistentReferenceMatches() {
        var sale=Sale.builder().id("S").receivedAmount(TEN).paymentMode("UPI").build();
        var receipt=Payment.builder().saleId("S").paymentMode("UPI").amount(TEN)
                .providerTransactionId("id").verificationStatus("VERIFIED").build();
        assertTrue(DailyClose.reconcile(LocalDate.now(),List.of(sale),List.of(receipt)).claims().getFirst().matched());
        receipt.setAmount(ONE);
        assertFalse(DailyClose.reconcile(LocalDate.now(),List.of(sale),List.of(receipt)).claims().getFirst().matched());
        assertFalse(DailyClose.reconcile(LocalDate.now(),List.of(sale),List.of(receipt,receipt)).issues().isEmpty());
    }

    @Test void ambiguousProductsAndWrongUnitsNeverEdit() throws Exception {
        var lines=new ObjectMapper().readTree("""
            [{"productName":"Basmati Rice","quantity":1,"unit":"kg"},{"productName":"Rice","quantity":2,"unit":"kg"}]
            """);
        for (var phrase:List.of("change rice to 2 kg","make it three","change basmati rice to 4 l",
                "change basmati rice to 0 kg","change basmati rice to 2 kg and 4 kg"))
            assertThrows(IllegalArgumentException.class,()->BillCorrection.parse(lines,phrase,Map.of()));
        assertEquals(valueOf(3),BillCorrection.parse(lines,"change basmati rice to three kg",Map.of()).items().getFirst().get("quantity"));
    }
}
