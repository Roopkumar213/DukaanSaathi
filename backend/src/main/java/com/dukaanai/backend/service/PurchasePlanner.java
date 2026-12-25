package com.dukaanai.backend.service;

import com.dukaanai.backend.entity.Product;
import com.dukaanai.backend.repository.ProductRepository;
import com.dukaanai.backend.repository.SaleRepository;
import jakarta.validation.constraints.*;
import lombok.RequiredArgsConstructor;
import org.springframework.data.annotation.Id;
import org.springframework.data.mongodb.core.MongoTemplate;
import org.springframework.data.mongodb.core.mapping.Document;
import org.springframework.data.mongodb.core.query.Criteria;
import org.springframework.data.mongodb.core.query.Query;
import org.springframework.stereotype.Service;

import java.math.*;
import java.time.*;
import java.util.*;
import static java.math.BigDecimal.ZERO;
import static com.dukaanai.backend.service.ShopQuestions.*;

@Service
@RequiredArgsConstructor
public class PurchasePlanner {
    private final ProductRepository products;
    private final SaleRepository sales;
    private final MongoTemplate mongo;

    public record Supply(@NotBlank @Size(max=80) String productId, @NotBlank @Size(max=30) String unit,
                         @NotNull @Positive @Digits(integer=8,fraction=2) BigDecimal cost,
                         @NotNull @Positive @Digits(integer=6,fraction=3) BigDecimal pack,
                         @Min(0) @Max(90) int lead, @Min(0) @Max(3650) int shelf,
                         @Size(max=80) String supplier) {}
    @Document("shop_supply")
    record Profile(@Id String id, String shopId, Supply supply) {}
    public record Line(String id,String name,String unit,BigDecimal stock,BigDecimal pace,Supply supply,
                       BigDecimal minimum,int target,int buy,BigDecimal spend,boolean late,String warning) {}
    public record Plan(BigDecimal budget,BigDecimal spent,List<Line> lines) {}

    public void save(String shop, Supply supply) {
        var product = products.findById(supply.productId()).filter(p -> shop.equals(p.getShopId()))
                .orElseThrow(() -> new IllegalArgumentException("Product unavailable"));
        if (!product.getUnit().equals(supply.unit())) throw new IllegalArgumentException("Refresh product units");
        mongo.save(new Profile(shop+":"+product.getId(),shop,supply));
    }

    static LocalDateTime start(LocalDate date) {
        return date.atStartOfDay(INDIA).withZoneSameInstant(ZoneId.systemDefault()).toLocalDateTime();
    }

    public Plan plan(String shop, BigDecimal budget, int horizon, Map<String,BigDecimal> incoming) {
        return plan(shop,budget,horizon,incoming,0);
    }

    public Plan plan(String shop, BigDecimal budget, int horizon, Map<String,BigDecimal> incoming, int change) {
        if (change < -50 || change > 200) throw new IllegalArgumentException("Check demand adjustment");
        if (budget == null || budget.signum()<0 || budget.scale()>2 || budget.compareTo(new BigDecimal("10000000"))>0
                || horizon<1 || horizon>60) throw new IllegalArgumentException("Check budget and coverage days");
        LocalDate today = LocalDate.now(INDIA);
        var week = start(today.minusDays(7));
        Map<String,BigDecimal> recent = new HashMap<>(), month = new HashMap<>();
        for (var sale : sales.inShopDay(shop,start(today.minusDays(28)),start(today))) {
            for (var item : sale.getItems()) {
                String key = item.getProductId()+":"+item.getUnit();
                month.merge(key,item.getQuantity(),BigDecimal::add);
                if (!sale.getCreatedAt().isBefore(week)) recent.merge(key,item.getQuantity(),BigDecimal::add);
            }
        }
        Map<String,Supply> config = new HashMap<>();
        for (var row : mongo.find(Query.query(Criteria.where("shopId").is(shop)),Profile.class))
            config.put(row.supply.productId(),row.supply);
        List<Line> lines = new ArrayList<>();
        for (var p : products.findByShopIdOrderByNameAsc(shop)) {
            String key = p.getId()+":"+p.getUnit();
            long age = p.getCreatedAt()==null ? 0 : java.time.temporal.ChronoUnit.DAYS.between(
                    p.getCreatedAt().atZone(ZoneId.systemDefault()).withZoneSameInstant(INDIA).toLocalDate(),today);
            long observed = Math.clamp(age,7,28);
            var weighted = recent.getOrDefault(key,ZERO).multiply(BigDecimal.valueOf(observed))
                    .add(month.getOrDefault(key,ZERO).multiply(BigDecimal.valueOf(7)));
            BigDecimal pace = weighted.multiply(BigDecimal.valueOf(100L+change))
                    .divide(BigDecimal.valueOf(1400L*observed),6,RoundingMode.HALF_UP);
            var supply = config.get(p.getId());
            if (supply!=null && !supply.unit.equals(p.getUnit())) supply=null;
            boolean young = p.getCreatedAt()==null || p.getCreatedAt().isAfter(week);
            lines.add(candidate(p,supply,pace,young,incoming.getOrDefault(p.getId(),ZERO)));
        }
        return allocate(budget,horizon,lines,incoming);
    }

    static Line candidate(Product p,Supply s,BigDecimal pace,boolean young,BigDecimal incoming) {
        if (incoming==null || incoming.signum()<0 || incoming.scale()>3 || incoming.precision()>12)
            throw new IllegalArgumentException("Check incoming quantities");
        String warning = s==null ? "Add buying details" : young ? "Needs 7 full days of history"
                : pace.signum()==0 ? "No recent sales. Check shelf." : "";
        boolean late = s!=null && p.getQuantity().compareTo(pace.multiply(BigDecimal.valueOf(s.lead)))<0;
        return new Line(p.getId(),p.getName(),p.getUnit(),p.getQuantity(),pace,s,p.getMinStock(),0,0,ZERO,late,warning);
    }

    // Prioritise coverage per rupee before reserves. A pack is indivisible.
    private record Option(int index,double score,boolean reserve) {}
    static Plan allocate(BigDecimal budget,int days,List<Line> lines,Map<String,BigDecimal> incoming) {
        var queue = new PriorityQueue<Option>(Comparator.comparing(Option::reserve)
                .thenComparing(Comparator.comparingDouble(Option::score).reversed()).thenComparingInt(Option::index));
        var result = new ArrayList<>(lines);
        for (int i=0;i<lines.size();i++) {
            Line l = lines.get(i);
            if (!l.warning.isEmpty()) continue;
            var s=l.supply;
            var projected=l.stock.add(incoming.getOrDefault(l.id,ZERO));
            var demand=l.pace.multiply(BigDecimal.valueOf(days+s.lead));
            var required=demand.add(l.minimum).subtract(projected).max(ZERO);
            var packs=required.divide(s.pack,0,RoundingMode.CEILING);
            String warning="";
            if (s.shelf>0) {
                var cap=l.pace.multiply(BigDecimal.valueOf(s.shelf+s.lead)).subtract(projected)
                        .max(ZERO).divide(s.pack,0,RoundingMode.DOWN);
                if (cap.compareTo(packs)<0) warning="Limited by shelf life";
                packs=packs.min(cap);
            }
            if (packs.compareTo(BigDecimal.valueOf(10000))>0) {
                warning="Check pack size and demand";
                packs=ZERO;
            }
            var line=new Line(l.id,l.name,l.unit,l.stock,l.pace,s,l.minimum,packs.intValue(),0,ZERO,l.late,warning);
            result.set(i,line);
            if (line.target>0) queue.add(option(i,line,projected,demand));
        }
        BigDecimal spent=ZERO;
        while (!queue.isEmpty()) {
            var next=queue.remove();
            var l=result.get(next.index);
            var s=l.supply;
            if (spent.add(s.cost).compareTo(budget)>0) continue;
            spent=spent.add(s.cost);
            var updated=new Line(l.id,l.name,l.unit,l.stock,l.pace,s,l.minimum,l.target,l.buy+1,l.spend.add(s.cost),l.late,l.warning);
            result.set(next.index,updated);
            if (updated.buy<l.target) queue.add(option(next.index,updated,l.stock.add(incoming.getOrDefault(l.id,ZERO)),
                    l.pace.multiply(BigDecimal.valueOf(days+s.lead))));
        }
        result.sort(Comparator.comparingInt(l -> l.buy>0 ? 0 : l.target>0 ? 1 : 2));
        return new Plan(budget,spent,result);
    }

    private static Option option(int index,Line line,BigDecimal available,BigDecimal demand) {
        var remaining=demand.subtract(available).subtract(line.supply.pack.multiply(BigDecimal.valueOf(line.buy)));
        boolean reserve=remaining.signum()<=0;
        double benefit=(reserve ? remaining.add(line.minimum) : remaining).min(line.supply.pack).doubleValue();
        return new Option(index,benefit/line.pace.doubleValue()/line.supply.cost.doubleValue(),reserve);
    }
}
