package com.dukaanai.backend.repository;

import com.dukaanai.backend.entity.InventoryTransaction;
import org.springframework.data.mongodb.repository.MongoRepository;
import org.springframework.stereotype.Repository;
import java.util.List;

@Repository
public interface InventoryTransactionRepository extends MongoRepository<InventoryTransaction, String> {
    List<InventoryTransaction> findByShopIdOrderByCreatedAtDesc(String shopId);
    List<InventoryTransaction> findByProductIdOrderByCreatedAtDesc(String productId);
}
