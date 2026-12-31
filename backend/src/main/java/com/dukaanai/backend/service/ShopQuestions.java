package com.dukaanai.backend.service;

import com.dukaanai.backend.entity.*;
import com.dukaanai.backend.repository.*;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import java.math.*;
import java.time.*;
import java.util.*;
import java.util.regex.Pattern;
import java.util.stream.Collectors;

@Service
@RequiredArgsConstructor
public class ShopQuestions {
    private final CustomerRepository customers;
    private final ProductRepository products;
    private final SaleRepository sales;
    private final PaymentRepository payments;
    public static final ZoneId INDIA = ZoneId.of("Asia/Kolkata");
    public static String fmt(BigDecimal n) { return n.stripTrailingZeros().toPlainString(); }
    static String money(BigDecimal n) { return "₹" + fmt(n); }
    public static boolean has(String q, String words) {
        return Pattern.compile("\\b(?:" + words + ")\\b").matcher(q).find();
    }
    static boolean named(String q, String name) {
        return name != null && !name.isBlank() && has(q, Pattern.quote(name.toLowerCase(Locale.ROOT)));
    }
    public static String normalize(String text) {
        return text.toLowerCase(Locale.ROOT).trim().replaceAll("\\s+", " ")
                .replaceAll("[.!?]+$", "").replaceAll("\\b(?:pendng|pendin|panding)\\b","pending")
                .replaceAll("\\b(?:paymnts|payements)\\b","payments")
                .replaceAll("\\b(?:katha|kata|khaata)\\b","khata")
                .replaceAll("\\b(?:inventry|inventori)\\b","inventory")
                .replaceAll("\\b(?:litres?|liters?)\\b","l")
                .replaceAll("\\b(?:kilograms?|kgs)\\b","kg")
                .replaceAll("\\bgrams?\\b","g").replaceAll("\\bone (?=l\\b|kg\\b)","1 ")
                .replaceAll("\\bten (?=rupees?)","10 ").replaceAll("\\bu p i\\b","upi");
    }

    public static class Context {
        public String customerId;
        public String product;
        public String page;
        public InventoryView inventory;
    }

    public enum InventoryView { CURRENT, MINIMUMS, LOW }

    public String inventoryAnswer(String shop, InventoryView view, Context ctx) {
        ctx.inventory = view;
        ctx.product = null;
        var all = products.findByShopIdOrderByNameAsc(shop);
        if (all.isEmpty()) return "Your inventory is empty.";
        if (view == InventoryView.LOW) {
            var low=all.stream().filter(p -> p.getQuantity().signum()>0 && p.getQuantity().compareTo(p.getMinStock())<=0).toList();
            var out=all.stream().filter(p -> p.getQuantity().signum()==0).map(Product::getName).toList();
            String summary=low.size()+" of "+all.size()+" products low on stock";
            if (!low.isEmpty()) summary+=": "+low.stream().map(p -> p.getName()+" "+fmt(p.getQuantity())+" "+p.getUnit()
                    +" (minimum "+fmt(p.getMinStock())+")").collect(Collectors.joining(", "));
            return summary+"."+(out.isEmpty()?"":" Out of stock: "+String.join(", ",out)+".");
        }
        return all.stream().map(p -> stockLine(p.getName(), p.getQuantity(), p.getUnit(),
                view == InventoryView.MINIMUMS ? p.getMinStock() : null))
                .collect(Collectors.joining(".\n", "", "."));
    }

    static String stockLine(String name, BigDecimal quantity, String unit, BigDecimal minimum) {
        return name + ": " + fmt(quantity) + " " + unit
                + (minimum == null ? "" : " (minimum " + fmt(minimum) + " " + unit + ")");
    }

    String readRecords(String shop,com.fasterxml.jackson.databind.JsonNode plan) {
        String op=plan.path("op").asText();
        if ("activity".equals(op)) {
            var s = sales.findFirstByShopIdOrderByCreatedAtDesc(shop).orElse(null);
            var p = payments.findFirstByShopIdOrderByCreatedAtDesc(shop).orElse(null);
            if (s==null && p==null) return "No sales or payments recorded.";
            if (s!=null && (p==null || !p.getCreatedAt().isAfter(s.getCreatedAt())))
                return "Latest sale or payment: sale to "+s.getCustomerName()+" for "+money(s.getTotalAmount())+" on "+local(s.getCreatedAt())+".";
            return "Latest sale or payment: payment from "+p.getCustomerName()+" of "+money(p.getAmount())+" on "+local(p.getCreatedAt())+".";
        }
        if ("highest".equals(op)) {
            var list=debts(shop);
            if(list.isEmpty()) return "No outstanding Khata payments.";
            var person=list.getFirst();
            return person.getName()+" owes "+money(person.getBalance())+", the highest outstanding balance.";
        }
        if ("share".equals(op)) {
            if(plan.has("a") && plan.has("b")) return percent(ShopIntent.number(plan.get("a")),ShopIntent.number(plan.get("b")));
            var list=debts(shop);
            String name=plan.path("customer").asText();
            var c=list.stream().filter(row->row.getName().equalsIgnoreCase(name)).findFirst();
            if(c.isEmpty()) return "Which customer's share of outstanding Khata do you mean?";
            return name+" accounts for "+percent(c.get().getBalance(),total(list));
        }
        String source=plan.path("source").asText();
        if(!List.of("sales","payments").contains(source)) return "Do you mean sales or payments?";
        LocalDate day;
        try { day=LocalDate.parse(plan.path("date").asText()); }
        catch (DateTimeException invalid) { return "Which calendar date do you mean?"; }
        boolean sale=source.equals("sales");
        boolean credit=plan.path("credit").asBoolean();
        if(credit && !sale) return "Do you mean credit sales or payments received?";
        String name=plan.path("customer").asText(null), mode=plan.path("method").asText(null);
        var start=midnight(day);
        var end=midnight(day.plusDays(1));
        String label=day+(name==null?"":" · "+name)+(mode==null?"":" · "+mode);
        if (sale) {
            var rows=sales.inShopDay(shop,start,end).stream()
                    .filter(s -> name==null || name.equalsIgnoreCase(s.getCustomerName()))
                    .filter(s -> mode==null || mode.equalsIgnoreCase(s.getPaymentMode()))
                    .filter(s -> !credit || s.getOutstandingAmount().signum()>0).toList();
            return label+" · "+rows.size()+(credit?" credit sales before repayments: ":" sales: ")+money(rows.stream()
                    .map(s -> credit?s.getOutstandingAmount():s.getTotalAmount()).reduce(BigDecimal.ZERO,BigDecimal::add));
        }
        var rows=payments.inShopDay(shop,start,end).stream()
                .filter(p -> name==null || name.equalsIgnoreCase(p.getCustomerName()))
                .filter(p -> mode==null || mode.equalsIgnoreCase(p.getPaymentMode())).toList();
        return label+" · "+rows.size()+" payments received: "+money(rows.stream().map(Payment::getAmount).reduce(BigDecimal.ZERO,BigDecimal::add));
    }
    private List<Customer> debts(String shop) {
        return customers.findByShopIdAndBalanceGreaterThanOrderByBalanceDesc(shop,BigDecimal.ZERO);
    }
    private BigDecimal total(List<Customer> list) {
        return list.stream().map(Customer::getBalance).reduce(BigDecimal.ZERO,BigDecimal::add);
    }
    private String percent(BigDecimal a, BigDecimal b) {
        return b.signum()==0 ? "No percentage for a zero total." :
                fmt(a.movePointRight(2).divide(b,2,RoundingMode.HALF_UP))+"% ("+money(a)+" of "+money(b)+").";
    }
    private static String local(LocalDateTime t) {
        return t.atZone(ZoneId.systemDefault()).withZoneSameInstant(INDIA).toLocalDateTime().withNano(0).toString().replace('T',' ');
    }
    private static LocalDateTime midnight(LocalDate d) {
        return d.atStartOfDay(INDIA).withZoneSameInstant(ZoneId.systemDefault()).toLocalDateTime();
    }
}
