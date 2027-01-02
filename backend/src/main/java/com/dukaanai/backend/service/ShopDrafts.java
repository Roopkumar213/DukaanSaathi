package com.dukaanai.backend.service;

import com.dukaanai.backend.dto.CustomerDtos.PaymentRecordRequest;
import com.dukaanai.backend.entity.*;
import com.dukaanai.backend.repository.CustomerRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.time.*;
import java.util.*;
import java.util.regex.Pattern;
import static com.dukaanai.backend.service.ShopQuestions.*;

@Service
@RequiredArgsConstructor
public class ShopDrafts {
    private final AssistantCommits commits;
    private final CustomerRepository customers;
    private final CustomerKhataService khata;
    private final VoiceBusinessTools tools;
    private final ShopQuestions questions;

    public record Repayment(String id,String shopId,String customerId,String name,BigDecimal balance, BigDecimal amount,
                            String method,LocalDate day,Instant expiry) {
        public String review() {
            if (method==null) return name+" paid "+money(amount)+". Was that cash or UPI?";
            return "Review "+day+": "+name+" paid "+money(amount)+" by "+method+
                    ". Remaining Khata "+money(balance.subtract(amount))+". Say confirm repayment or cancel.";
        }
        public Repayment method(String mode) { return new Repayment(id,shopId,customerId,name,balance,amount,mode,day,expiry); }
    }

    @Transactional
    public String save(String shop,Repayment r) {
        var c=customers.findById(r.customerId()).filter(x -> shop.equals(x.getShopId())).orElseThrow(IllegalArgumentException::new);
        if (!shop.equals(r.shopId()) || r.method()==null || !LocalDate.now(INDIA).equals(r.day()) || Instant.now().isAfter(r.expiry())
                || !c.getName().equals(r.name()) || c.getBalance().compareTo(r.balance())!=0)
            throw new IllegalArgumentException("Khata changed or draft expired. Review the balance and start again.");
        commits.claim(shop,"repayment",r.id());
        var saved=khata.recordPayment(shop,c.getId(),PaymentRecordRequest.builder().amount(r.amount()).paymentMode(r.method()).build());
        return "Recorded "+money(r.amount())+" for "+r.name()+". Remaining Khata "+money(saved.getBalance())+".";
    }

}
