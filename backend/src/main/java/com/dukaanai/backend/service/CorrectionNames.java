package com.dukaanai.backend.service;

import com.dukaanai.backend.repository.ProductRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.data.annotation.Id;
import org.springframework.data.mongodb.core.MongoTemplate;
import org.springframework.data.mongodb.core.mapping.Document;
import org.springframework.data.mongodb.core.query.Criteria;
import org.springframework.data.mongodb.core.query.Query;
import org.springframework.stereotype.Service;

import java.util.Locale;
import java.util.Map;
import java.util.stream.Collectors;

@Service
@RequiredArgsConstructor
public class CorrectionNames {
    private final MongoTemplate mongo;
    private final ProductRepository products;

    @Document("correction_names")
    record Alias(@Id String id,String shopId,String productId,String name) {}

    public Map<String,String> names(String shop) {
        return mongo.find(Query.query(Criteria.where("shopId").is(shop)),Alias.class).stream()
                .collect(Collectors.toMap(Alias::productId,Alias::name));
    }

    public void approve(String shop,String productId,String input) {
        products.findById(productId).filter(p -> shop.equals(p.getShopId()))
                .orElseThrow(() -> new IllegalArgumentException("Product unavailable"));
        String id=shop+":"+productId;
        String name=input.trim().toLowerCase(Locale.ROOT);
        if (name.isEmpty()) {
            mongo.remove(Query.query(Criteria.where("_id").is(id).and("shopId").is(shop)),Alias.class);
            return;
        }
        if (!name.matches("[a-z][a-z ]{1,39}") || names(shop).entrySet().stream()
                .anyMatch(e -> !productId.equals(e.getKey()) && name.equals(e.getValue())))
            throw new IllegalArgumentException("Use a unique correction name");
        mongo.save(new Alias(id,shop,productId,name));
    }
}
