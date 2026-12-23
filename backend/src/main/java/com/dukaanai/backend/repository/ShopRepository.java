package com.dukaanai.backend.repository;

import com.dukaanai.backend.entity.Shop;
import org.springframework.data.mongodb.repository.MongoRepository;
import org.springframework.stereotype.Repository;
import java.util.Optional;

@Repository
public interface ShopRepository extends MongoRepository<Shop, String> {
    Optional<Shop> findFirstByOwnerId(String ownerId);
}
