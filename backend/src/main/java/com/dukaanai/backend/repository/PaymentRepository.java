package com.dukaanai.backend.repository;

import com.dukaanai.backend.entity.Payment;
import org.springframework.data.mongodb.repository.MongoRepository;
import org.springframework.stereotype.Repository;
import java.util.List;

@Repository
public interface PaymentRepository extends MongoRepository<Payment, String> {
    List<Payment> findByShopIdOrderByCreatedAtDesc(String shopId);
    List<Payment> findByCustomerIdOrderByCreatedAtDesc(String customerId);
    java.util.Optional<Payment> findByShopIdAndProviderTransactionId(String shopId, String providerTransactionId);
    boolean existsByShopIdAndProviderTransactionId(String shopId, String providerTransactionId);
}
