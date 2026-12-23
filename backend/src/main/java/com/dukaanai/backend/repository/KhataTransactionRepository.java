package com.dukaanai.backend.repository;

import com.dukaanai.backend.entity.KhataTransaction;
import org.springframework.data.mongodb.repository.MongoRepository;
import org.springframework.stereotype.Repository;
import java.util.List;

@Repository
public interface KhataTransactionRepository extends MongoRepository<KhataTransaction, String> {
    List<KhataTransaction> findByShopIdOrderByCreatedAtDesc(String shopId);
    List<KhataTransaction> findByCustomerIdOrderByCreatedAtDesc(String customerId);
}
