package com.dukaanai.backend.repository;

import com.dukaanai.backend.entity.Payment;
import org.springframework.data.mongodb.repository.MongoRepository;
import org.springframework.stereotype.Repository;
import java.util.List;

@Repository
public interface PaymentRepository extends MongoRepository<Payment, String> {
    java.util.Optional<Payment> findFirstByShopIdOrderByCreatedAtDesc(String shopId);
    @org.springframework.data.mongodb.repository.Query("{'shopId': ?0, 'createdAt': {'$gte': ?1, '$lt': ?2}}")
    List<Payment> inShopDay(
            String shopId, java.time.LocalDateTime start, java.time.LocalDateTime end);
    List<Payment> findByShopIdOrderByCreatedAtDesc(String shopId);
    List<Payment> findByCustomerIdOrderByCreatedAtDesc(String customerId);
    java.util.Optional<Payment> findByShopIdAndProviderTransactionId(String shopId, String providerTransactionId);
    boolean existsByShopIdAndProviderTransactionId(String shopId, String providerTransactionId);
}
