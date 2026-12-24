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
    private final CustomerRepository customers;
    private final CustomerKhataService khata;
    private final VoiceBusinessTools tools;
    private final ShopQuestions questions;

    public record Repayment(String customerId,String name,BigDecimal balance, BigDecimal amount,
                            String method,LocalDate day,Instant expiry) {
        public String review() {
            if (method==null) return name+" paid "+money(amount)+". Was that cash or UPI?";
            return "Review "+day+": "+name+" paid "+money(amount)+" by "+method+
                    ". Remaining Khata "+money(balance.subtract(amount))+". Say confirm repayment or cancel.";
        }
        public Repayment method(String mode) { return new Repayment(customerId,name,balance,amount,mode,day,expiry); }
    }

    public Repayment repayment(String shop,String q,String previous) {
        if (has(q,"sold|sale|selling|sell|how|what|when|who|did|has|show|list|total|if|suppose|hypothetical")) return null;
        if (!has(q,"paid|repaid|repayment|repay|payment from|payment of|record .*payment|received .*from")) {
            if (has(q,"cash|upi") && has(q,"khata|customer|rupees") && !has(q,"add|stock|inventory"))
                throw new IllegalArgumentException("Was this a repayment? Repeat the customer name, amount and method.");
            return null;
        }
        if (has(q,"yesterday|tomorrow|last|on|not cash|not upi|minus|not paid|never|didn't|did not pay|no payment") || q.matches(".*\\d[/\\-]\\d.*"))
            throw new IllegalArgumentException("I can only draft a payment received today. Please confirm the date and details.");
        var people=customers.findByShopIdOrderByNameAsc(shop);
        var exact=people.stream().filter(c -> named(q,c.getName())).toList();
        Customer c=exact.size()==1?exact.getFirst():null;
        if (exact.isEmpty() && previous!=null && !has(q,"from|for|by|to") && q.matches("(?:record |draft )?(?:a )?[₹\\d. ]+(?:rupees? )?(?:cash |upi )?repayment"))
            c=people.stream().filter(x -> previous.equals(x.getId())).findFirst().orElse(null);
        if (c==null) throw new IllegalArgumentException("Which customer paid? Repeat the exact Khata name, amount and cash or UPI.");
        String rest=q.replace(c.getName().toLowerCase(Locale.ROOT),"");
        var match=Pattern.compile("(?<![\\w.\\-])\\d+(?:\\.\\d{1,2})?(?![\\w.])").matcher(rest);
        if (!match.find()) throw new IllegalArgumentException("How much did "+c.getName()+" pay? Repeat the name, amount and method.");
        var amount=new BigDecimal(match.group());
        if (match.find() || amount.signum()<=0 || amount.compareTo(c.getBalance())>0)
            throw new IllegalArgumentException("Give one positive payment up to "+money(c.getBalance())+" for "+c.getName()+".");
        boolean cash=has(q,"cash"),upi=has(q,"upi");
        return new Repayment(c.getId(),c.getName(),c.getBalance(),amount,cash==upi?null:cash?"CASH":"UPI",
                LocalDate.now(INDIA),Instant.now().plusSeconds(900));
    }

    @Transactional
    public String save(String shop,Repayment r) {
        var c=customers.findById(r.customerId()).filter(x -> shop.equals(x.getShopId())).orElseThrow(IllegalArgumentException::new);
        if (r.method()==null || !LocalDate.now(INDIA).equals(r.day()) || Instant.now().isAfter(r.expiry())
                || !c.getName().equals(r.name()) || c.getBalance().compareTo(r.balance())!=0)
            throw new IllegalArgumentException("Khata changed or draft expired. Review the balance and start again.");
        var saved=khata.recordPayment(shop,c.getId(),PaymentRecordRequest.builder().amount(r.amount()).paymentMode(r.method()).build());
        return "Recorded "+money(r.amount())+" for "+r.name()+". Remaining Khata "+money(saved.getBalance())+".";
    }

    private static final Pattern ITEM=Pattern.compile("(?<![\\w.\\-])(\\d+(?:\\.\\d{1,3})?)\\s*(kg|g|l|bags?|pcs)\\b");
    public record Line(Product product,BigDecimal qty) {}
    public Line line(String shop,String q) {
        var item=ITEM.matcher(q);
        if (!item.find()) return null;
        String unit=item.group(2);
        BigDecimal qty=new BigDecimal(item.group(1));
        if (item.find()) return null;
        var matches=questions.matches(shop,q);
        if (matches.size()!=1) return null;
        var p=matches.getFirst();
        if (unit.equals("g") && p.getUnit().equalsIgnoreCase("kg")) qty=qty.movePointLeft(3).stripTrailingZeros();
        else if (!unit.equalsIgnoreCase(p.getUnit())) return null;
        return new Line(p,qty);
    }

    public VoiceBusinessTools.ToolExecutionResult sale(String shop,String q) {
        if (!has(q,"sold|sale") || !has(q,"cash|upi") || has(q,"and|or|credit|partial|yesterday|not paid|unpaid|no cash|no upi|not cash|not upi")
                || has(q,"how|what|show|list|total|if|suppose|hypothetical") || (has(q,"cash") && has(q,"upi"))) return null;
        var line=line(shop,q);
        if (line==null) return null;
        var p=line.product();
        if (has(q,"not a sale|do not sell|did not sell|didn't sell|not fully|not received|minus"))
            throw new IllegalArgumentException("No sale saved. Please clarify the sale and payment.");
        var to=Pattern.compile("\\bto (.+?)(?= for |,| received | paid | today|[.;]|$)").matcher(q);
        String customer=to.find()?to.group(1).trim():"Walk-in";
        if (customer.isBlank() || customer.equals("Walk-in") && has(q,"to")) return null;
        var total=p.getPrice().multiply(line.qty()).setScale(2,java.math.RoundingMode.HALF_UP);
        var quoted=Pattern.compile("\\bfor [₹ ]*(\\d+(?:\\.\\d+)?)").matcher(q);
        if (quoted.find() && total.compareTo(new BigDecimal(quoted.group(1)))!=0)
            throw new IllegalArgumentException("Catalog total is "+money(total)+". Please check the quantity and price.");
        var paid=Pattern.compile("\\b(?:paid|received) [₹ ]*(\\d+(?:\\.\\d+)?)").matcher(q);
        BigDecimal amount=paid.find()?new BigDecimal(paid.group(1)):null;
        if (amount==null && has(q,"cash sale|upi sale|paid fully|fully paid|full cash|full upi")) amount=total;
        if (amount==null) return null;
        if (amount.compareTo(total)>0 || amount.scale()>2 || amount.signum()<=0)
            throw new IllegalArgumentException("Check the amount received. The bill is "+money(total)+".");
        if (amount.compareTo(total)<0 && customer.equals("Walk-in"))
            throw new IllegalArgumentException("Who owes the remaining amount? Include their name in the sale.");
        return tools.calculateSale(shop,customer,List.of(Map.of("name",p.getName(),"quantity",line.qty(),"unit",p.getUnit())),
                has(q,"cash")?"CASH":"UPI",amount,q);
    }
}
