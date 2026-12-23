package com.dukaanai.backend.repository;

import com.dukaanai.backend.entity.Product;
import org.springframework.data.mongodb.repository.MongoRepository;
import org.springframework.data.mongodb.repository.Query;
import org.springframework.stereotype.Repository;
import java.util.List;
import java.util.Optional;

@Repository
public interface ProductRepository extends MongoRepository<Product, String> {
    List<Product> findByShopIdOrderByNameAsc(String shopId);

    List<Product> findByShopIdOrderByCreatedAtDesc(String shopId);

    Optional<Product> findByShopIdAndNameIgnoreCase(String shopId, String name);

    List<Product> findByShopIdAndNameContainingIgnoreCase(String shopId, String query);

    @Query("{'shopId': ?0, '$expr': {'$lte': ['$quantity', '$minStock']}}")
    List<Product> findLowStockProducts(String shopId);
}
