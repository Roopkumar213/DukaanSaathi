package com.dukaanai.backend.repository;

import com.dukaanai.backend.entity.Sale;
import org.springframework.data.mongodb.repository.Aggregation;
import org.springframework.data.mongodb.repository.MongoRepository;
import org.springframework.data.mongodb.repository.Query;
import org.springframework.stereotype.Repository;
import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Optional;

@Repository
public interface SaleRepository extends MongoRepository<Sale, String> {
    java.util.Optional<Sale> findFirstByShopIdOrderByCreatedAtDesc(String shopId);
    @org.springframework.data.mongodb.repository.Query("{'shopId': ?0, 'createdAt': {'$gte': ?1, '$lt': ?2}}")
    List<Sale> inShopDay(
            String shopId, java.time.LocalDateTime start, java.time.LocalDateTime end);
    List<Sale> findByShopIdOrderByCreatedAtDesc(String shopId);

    @Query(value = "{'shopId': ?0, 'createdAt': {$gte: ?1, $lte: ?2}}", sort = "{'createdAt': -1}")
    List<Sale> findByShopIdAndCreatedAtBetweenOrderByCreatedAtDesc(String shopId, LocalDateTime start, LocalDateTime end);

    List<Sale> findByShopIdAndCustomerNameContainingIgnoreCaseOrderByCreatedAtDesc(String shopId, String customerName);

    List<Sale> findByCustomerIdOrderByCreatedAtDesc(String customerId);

    record Totals(BigDecimal total, BigDecimal received, long transactions) {}

    @Aggregation(pipeline = {
            "{$match: {shopId: ?0, createdAt: {$gte: ?1}}}",
            "{$group: {_id: null, total: {$sum: '$totalAmount'}, received: {$sum: '$receivedAmount'}, transactions: {$sum: 1}}}"
    })
    Optional<Totals> totalsSince(String shopId, LocalDateTime since);
}
