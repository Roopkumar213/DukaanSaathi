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
    private static final Pattern DATE = Pattern.compile("\\b(january|february|march|april|may|june|july|august|september|october|november|december) (\\d{1,2})(?:st|nd|rd|th)?(?:,? (\\d{4}))?\\b");
    // Allow one transcription or typing error in read-only intent words.
    // Customer names, numbers and confirmation commands are never fuzzy-matched.
    static boolean closeWord(String word,String target) {
        if (word.length()<5 || Math.abs(word.length()-target.length())>1) return false;
        int i=0,j=0,errors=0;
        while (i<word.length() && j<target.length()) {
            if (word.charAt(i)==target.charAt(j)) { i++; j++; continue; }
            if (++errors>1) return false;
            if (word.length()==target.length() && i+1<word.length()
                    && word.charAt(i)==target.charAt(j+1) && word.charAt(i+1)==target.charAt(j)) { i+=2; j+=2; }
            else if (word.length()>target.length()) i++;
            else if (word.length()<target.length()) j++;
            else { i++; j++; }
        }
        return errors+word.length()-i+target.length()-j<=1;
    }
    static boolean asksPending(String q) {
        String[] words=q.split("\\W+");
        for(int i=1;i<words.length;i++)
            if(closeWord(words[i-1],"pending") && (closeWord(words[i],"payment") || closeWord(words[i],"payments"))) return true;
        return false;
    }
    private static final Pattern NUMBER = Pattern.compile("(?<![\\w.])\\d+(?:\\.\\d+)?");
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

    private static final String AMOUNT="(\\d+(?:\\.\\d+)?)";
    private static final Pattern COST=Pattern.compile("\\b"+AMOUNT+" (kg|l|g|bags?) costs? (?:\\u20b9|rs\\.? *)?"+AMOUNT+
            "(?: rupees?)?[,; ]+how much (?:do|does|would|will) "+AMOUNT+" (kg|l|g|bags?) cost\\b");
    private static final List<String> COUNTS=List.of("zero","one","two","three","four","five","six","seven","eight","nine","ten","eleven","twelve");
    private static final Pattern BAGS=Pattern.compile("\\b(?:fill|pack|make) (\\d+|"+String.join("|",COUNTS)+") "+AMOUNT+" (kg|g|l) bags? of (.+?)(?= with | from | using |[?.;]|$)");

    static String stockLine(String name, BigDecimal quantity, String unit, BigDecimal minimum) {
        return name + ": " + fmt(quantity) + " " + unit
                + (minimum == null ? "" : " (minimum " + fmt(minimum) + " " + unit + ")");
    }

    private static boolean inventoryList(String q) {
        // Leave filtered searches, price requests and stock changes to their own handlers.
        return q.matches("(?:please )?(?:(?:can|could|would) you )?(?:list(?: out)?|show|read out|tell|give|what are|which)"
                + "(?: me)?(?: all)?(?: the| my| our| those| these)? (?:products|items|inventory)"
                + "(?: (?:in|and|with|their|the|my|our|current|available|inventory|stock|on hand|minimum|min|thresholds?|levels?|quantit(?:y|ies)|please))*")
                && !q.matches("show me (?:the )?inventory");
    }

    private String stockAnswer(String shop,String q,Context ctx) {
        if (has(q,"low on stock|low stock|low-stock|running low|below minimum|below their minimum")) {
            return inventoryAnswer(shop, InventoryView.LOW, ctx);
        }
        if (inventoryList(q)) {
            return inventoryAnswer(shop, has(q, "minimum|min|threshold|thresholds")
                    ? InventoryView.MINIMUMS : InventoryView.CURRENT, ctx);
        }
        var bags=BAGS.matcher(q);
        if (bags.find()) {
            String name=bags.group(4).trim();
            var p=products.findByShopIdAndNameIgnoreCase(shop,name).orElse(null);
            if (p==null) return "Which inventory product should I compare?";
            int n=COUNTS.indexOf(bags.group(1));
            BigDecimal need=new BigDecimal(bags.group(2)).multiply(n<0?new BigDecimal(bags.group(1)):BigDecimal.valueOf(n));
            if (need.signum()<=0) return "Please give a positive bag count and size.";
            if (bags.group(3).equals("g") && p.getUnit().equalsIgnoreCase("kg")) need=need.movePointLeft(3);
            else if (!bags.group(3).equalsIgnoreCase(p.getUnit())) return "Please specify bag size in "+p.getUnit()+".";
            ctx.product=p.getName();
            var left=p.getQuantity().subtract(need);
            String unit=" "+p.getUnit();
            return (left.signum()<0?"No. ":"Yes. ")+"You need "+fmt(need)+unit+" of "+p.getName()+" and have "
                    +fmt(p.getQuantity())+unit+". "+fmt(left.abs())+unit+(left.signum()<0?" short.":" left.");
        }
        if (has(q,"stock|available|have left") && has(q,"price|rate|cost") && !has(q,"add|sell|sold|draft|change|set|remove")) {
            var found=matches(shop,q);
            if (found.size()==1) {
                var p=found.getFirst();
                ctx.product=p.getName();
                return p.getName()+": "+fmt(p.getQuantity())+" "+p.getUnit()+" in stock, "+money(p.getPrice())+" per "+p.getUnit()+".";
            }
        }
        return null;
    }

    // These questions need specific ledger/date filters that a generic daily plan cannot carry.
    public boolean requiresRecords(String q) {
        if (has(q,"do not check|don't check|never check|do not look up|don't look up")) return false;
        return asksPending(q) || has(q,"pending payments?|spending payments?|highest outstanding|largest balance")
                || has(q,"percent|percentage|per cent") && has(q,"outstanding|debt|that|of")
                || has(q,"activity|event|log") && has(q,"latest|last|most recent")
                || has(q,"minimum|threshold|my stock") && has(q,"sell|selling")
                || has(q,"low stock|low on stock|below minimum|running low")
                || has(q,"owed|owes") && has(q,"paid|repaid") && has(q,"yesterday|hypothetical|suppose")
                || has(q,"sell|sold") && has(q,"if|suppose|hypothetical") && has(q,"remain|left|remaining")
                || q.matches("(?:please )?(?:open|navigate to|go to|show me the) (?:the )?inventory(?: page)?(?:,.*)?")
                || (DATE.matcher(q).find() || has(q,"yesterday")) && has(q,"sales?|sell|sold|payments?|pay|paid|received|receipts")
                    && has(q,"how|what|show|list|total|report|summary");
    }

    // Returns null when the request belongs to the conversational or draft flow.
    public String answer(String shop, String q, Context ctx) {
        String previous = ctx.customerId;
        ctx.customerId = null;
        ctx.page = null;
        var cost=COST.matcher(q);
        if (cost.find()) {
            BigDecimal base=new BigDecimal(cost.group(1));
            if (base.signum()==0 || !cost.group(2).replaceFirst("s$","").equals(cost.group(5).replaceFirst("s$","")))
                return "Please give a positive starting quantity and matching units.";
            var amount=new BigDecimal(cost.group(3)).multiply(new BigDecimal(cost.group(4))).divide(base,2,RoundingMode.HALF_UP);
            return "Hypothetical cost: "+money(amount)+". No records changed.";
        }
        if (!has(q,"if|suppose|hypothetical|assuming|do not check|don't check")) {
            var stock=stockAnswer(shop,q,ctx);
            if (stock!=null) return stock;
        }
        var nums = NUMBER.matcher(q).results().map(m -> new BigDecimal(m.group())).toList();
        if (has(q,"percent|percentage|per cent") || q.contains("%")) {
            if (nums.size()==2) return percent(nums.getFirst(), nums.getLast());
            if (nums.isEmpty() && has(q,"outstanding|khata|debt|due|that")) {
                var debts = debts(shop);
                var named = debts.stream().filter(c -> named(q,c.getName())).toList();
                var person = named.size()==1 ? named.getFirst() : has(q,"that|it|his|her") && named.isEmpty()
                        ? debts.stream().filter(c -> c.getId().equals(previous)).findFirst().orElse(null) : null;
                if (person!=null) {
                    ctx.customerId = person.getId();
                    return person.getName()+" accounts for "+percent(person.getBalance(),total(debts));
                }
                return "Which customer’s share of outstanding Khata do you mean?";
            }
            return "Give the amount and the total to calculate the percentage.";
        }
        if (has(q,"if|suppose|imagine|hypothetical|hypothetically|assuming|what would|let.s say") || (has(q,"owed") && has(q,"paid|repaid"))) {
            if (nums.size()==2 && has(q,"owed|owes|debt|khata") && has(q,"paid|repaid"))
                return "Hypothetical balance: "+money(nums.getFirst().subtract(nums.getLast()))+". No records changed.";
            if (has(q,"sell|sold") && has(q,"remain|remains|remaining|left|hypothetical|would")) {
                if (nums.size()==2 && q.indexOf(nums.getFirst().toPlainString()) < (q.contains("sell") ? q.indexOf("sell") : q.indexOf("sold")) && has(q,"kg") && !has(q,"g|l"))
                    return "Hypothetical remaining stock: "+fmt(nums.getFirst().subtract(nums.getLast()))+" kg. No records changed.";
                if (nums.size()==1) {
                    var p = product(shop,q,ctx.product);
                    if (p!=null && has(q,Pattern.quote(p.getUnit().toLowerCase(Locale.ROOT))))
                        return "Hypothetical remaining "+p.getName()+": "+fmt(p.getQuantity().subtract(nums.getFirst()))+" "+p.getUnit()+". No records changed.";
                }
            }
            return "For this example, what are the starting amount and the amount to subtract? No records changed.";
        }
        if (q.matches("(?:please )?(?:open|navigate to|go to|show me the) (?:the )?inventory(?: page)?(?:,.*)?")) {
            ctx.page="inventory";
            return "Opening inventory.";
        }
        if (has(q,"latest|last|most recent") && has(q,"activity|event|log")) {
            var s = sales.findFirstByShopIdOrderByCreatedAtDesc(shop).orElse(null);
            var p = payments.findFirstByShopIdOrderByCreatedAtDesc(shop).orElse(null);
            if (s==null && p==null) return "No sales or payments recorded.";
            if (s!=null && (p==null || !p.getCreatedAt().isAfter(s.getCreatedAt())))
                return "Latest sale or payment: sale to "+s.getCustomerName()+" for "+money(s.getTotalAmount())+" on "+local(s.getCreatedAt())+".";
            return "Latest sale or payment: payment from "+p.getCustomerName()+" of "+money(p.getAmount())+" on "+local(p.getCreatedAt())+".";
        }
        if ((asksPending(q) || has(q,"pending payments?|spending payments?|who owes|who has outstanding|receivables|most debt") || (has(q,"highest|largest|most") && has(q,"owes|owe|balance|debt|outstanding|khata")))
                && !has(q,"sold|sales|record|add|paid|stock|product")) {
            var debts=debts(shop);
            if (debts.isEmpty()) return "No outstanding Khata payments.";
            if (has(q,"highest|largest|most")) {
                var c=debts.getFirst();
                ctx.customerId=c.getId();
                return c.getName()+" owes "+money(c.getBalance())+", the highest outstanding balance.";
            }
            return "Total outstanding "+money(total(debts))+": "+debts.stream()
                    .map(c -> c.getName()+" "+money(c.getBalance())).collect(Collectors.joining(", "))+".";
        }
        if (has(q,"my stock") && has(q,"sell|selling") && !has(q,"minimum|threshold|safety stock"))
            return "Do you mean the quantity available, or how much you can sell before reaching minimum stock?";
        if (has(q,"minimum|min|threshold|safety stock") && has(q,"sell|selling")) {
            var p=product(shop,q,ctx.product);
            if (p==null) return "Which product’s minimum stock do you mean?";
            ctx.product=p.getName();
            var margin=p.getQuantity().subtract(p.getMinStock());
            if (margin.signum()<=0) return p.getName()+" is already at or below minimum stock.";
            String qty=fmt(margin)+" "+p.getUnit();
            return "Using "+p.getName()+" stock of "+fmt(p.getQuantity())+" "+p.getUnit()+". Selling "+qty+" reaches the minimum of "+fmt(p.getMinStock())+" "+p.getUnit()+". Sell less than "+qty+" to stay above it.";
        }
        if (has(q,"stock|inventory|available") && has(q,"and|both") && !has(q,"add|sold|sell|remove|draft|update")) {
            var matches=matches(shop,q);
            if (matches.size()>1) return matches.stream().map(p -> p.getName()+": "+fmt(p.getQuantity())+" "+p.getUnit()).collect(Collectors.joining("; "));
        }
        var date=DATE.matcher(q);
        boolean explicit=date.find();
        if ((explicit || has(q,"yesterday|today")) && has(q,"sales?|sell|sold|payments?|pay|paid|received|receipts")
                && (has(q,"how|what|show|list|total|report|summary") || q.matches("(?:yesterday|today)'?s? (?:sales|payments)"))
                && !has(q,"draft|record|add|confirm|cancel")) {
            LocalDate day=LocalDate.now(INDIA);
            try {
                if (explicit) day=LocalDate.of(date.group(3)==null?day.getYear():Integer.parseInt(date.group(3)),
                        Month.valueOf(date.group(1).toUpperCase(Locale.ROOT)),Integer.parseInt(date.group(2)));
                else if (q.contains("yesterday")) day=day.minusDays(1);
            } catch (DateTimeException e) { return "Please check the calendar date."; }
            if (!explicit && !q.contains("yesterday") && has(q,"sales") && !has(q,"credit|to|cash|upi")) return null;
            return transactions(shop,q,day);
        }
        return null;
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
    public List<Product> matches(String shop,String q) {
        return products.findByShopIdOrderByNameAsc(shop).stream().filter(p -> named(q,p.getName())).toList();
    }
    private Product product(String shop,String q,String previous) {
        var list=matches(shop,q);
        if (list.isEmpty() && previous!=null && has(q,"it|that|this"))
            return products.findByShopIdAndNameIgnoreCase(shop,previous).orElse(null);
        return list.size()==1 ? list.getFirst() : null;
    }
    private static String local(LocalDateTime t) {
        return t.atZone(ZoneId.systemDefault()).withZoneSameInstant(INDIA).toLocalDateTime().withNano(0).toString().replace('T',' ');
    }
    private static LocalDateTime midnight(LocalDate d) {
        return d.atStartOfDay(INDIA).withZoneSameInstant(ZoneId.systemDefault()).toLocalDateTime();
    }
    private String transactions(String shop,String q,LocalDate day) {
        var start=midnight(day);
        var end=midnight(day.plusDays(1));
        boolean sale=has(q,"sell|sales?|sold");
        String mode=has(q,"upi")?"UPI":has(q,"cash")?"CASH":null;
        boolean credit=has(q,"credit|khata");
        var filter=Pattern.compile(sale?"\\b(?:sell|sold|sales?) to (.+?)(?= on | by | before | yesterday| today|$)"
                :"\\b(?:did |from )(.+?)(?= pay\\b| by | on | yesterday| today|$)").matcher(q);
        String name=filter.find()?filter.group(1).trim():null;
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
}
