package com.dukaanai.backend.service;

import com.dukaanai.backend.entity.Payment;
import com.dukaanai.backend.entity.Sale;
import com.dukaanai.backend.repository.PaymentRepository;
import com.dukaanai.backend.repository.SaleRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.*;
import static java.math.BigDecimal.ZERO;

@Service
@RequiredArgsConstructor
public class DailyClose {
    private final SaleRepository sales;
    private final PaymentRepository payments;

    public record Claim(String id, String customer, BigDecimal amount, String reference, boolean matched) {}
    public record Receipt(String reference,BigDecimal amount) {}
    public record Summary(String date, BigDecimal cashSales, BigDecimal repayments, BigDecimal credit,
                          BigDecimal other, List<Claim> claims, List<Receipt> unlinked, List<String> issues) {}

    public Summary read(String shop, LocalDate date) {
        var start = PurchasePlanner.start(date);
        var end = PurchasePlanner.start(date.plusDays(1));
        return reconcile(date, sales.inShopDay(shop,start,end), payments.inShopDay(shop,start,end));
    }

    static Summary reconcile(LocalDate date,List<Sale> bills,List<Payment> records) {
        BigDecimal cash=ZERO, repaid=ZERO, credit=ZERO, other=ZERO;
        var claims=new ArrayList<Claim>();
        var receipts=new ArrayList<Receipt>();
        var issues=new ArrayList<String>();
        Map<String,List<Payment>> checkout=new HashMap<>();
        Set<String> references=new HashSet<>();
        for (var p:records) {
            if (p.getSaleId()!=null) {
                checkout.computeIfAbsent(p.getSaleId(),key->new ArrayList<>()).add(p);
                continue;
            }
            if (verified(p)) {
                receipts.add(new Receipt(p.getProviderTransactionId(),p.getAmount()));
                continue;
            }
            if (p.getCustomerId()==null) {
                issues.add("Unlinked payment "+p.getId()+" needs review");
                continue;
            }
            switch (p.getPaymentMode()) {
                case "CASH" -> repaid=repaid.add(p.getAmount());
                case "UPI" -> claims.add(new Claim(p.getId(),p.getCustomerName(),p.getAmount(),p.getProviderTransactionId(),false));
                case "CARD" -> other=other.add(p.getAmount());
                default -> issues.add("Check repayment method for "+p.getId());
            }
        }
        // A sale and its checkout payment represent the same money. Sum checkout amounts once.
        for (var sale:bills) {
            credit=credit.add(sale.getOutstandingAmount());
            var rows=checkout.remove(sale.getId());
            var amount=sale.getReceivedAmount();
            if (amount.signum()==0 && rows==null) continue;
            var row=rows!=null && rows.size()==1 ? rows.getFirst() : null;
            boolean consistent=row!=null && row.getAmount().compareTo(amount)==0
                    && sale.getPaymentMode().equals(row.getPaymentMode());
            if (!consistent) issues.add("Check payment record for bill "+sale.getId());
            switch (sale.getPaymentMode()) {
                case "CASH" -> cash=cash.add(amount);
                case "CARD" -> other=other.add(amount);
                case "UPI" -> {
                    String reference=consistent ? row.getProviderTransactionId() : null;
                    boolean matched=consistent && verified(row) && references.add(reference);
                    claims.add(new Claim(sale.getId(),sale.getCustomerName(),amount,reference,matched));
                }
                default -> issues.add("Separate the payment methods for bill "+sale.getId());
            }
        }
        checkout.keySet().forEach(id->issues.add("Payment for another business day or missing bill "+id));
        return new Summary(date.toString(),cash,repaid,credit,other,claims,receipts,issues);
    }

    private static boolean verified(Payment payment) {
        return "UPI".equals(payment.getPaymentMode()) && "VERIFIED".equals(payment.getVerificationStatus())
                && payment.getProviderTransactionId()!=null && !payment.getProviderTransactionId().isBlank();
    }
}
