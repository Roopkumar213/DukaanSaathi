package com.dukaanai.backend.repository;

import com.dukaanai.backend.entity.Customer;
import org.springframework.data.mongodb.repository.MongoRepository;
import org.springframework.data.mongodb.repository.Query;
import org.springframework.stereotype.Repository;
import java.math.BigDecimal;
import java.util.List;
import java.util.Optional;

@Repository
public interface CustomerRepository extends MongoRepository<Customer, String> {
    List<Customer> findByShopIdOrderByNameAsc(String shopId);

    Optional<Customer> findByShopIdAndNameIgnoreCase(String shopId, String name);

    List<Customer> findByShopIdAndBalanceGreaterThanOrderByBalanceDesc(String shopId, BigDecimal balance);

    @Query("{'shopId': ?0, '$or': [{'name': {$regex: ?1, $options: 'i'}}, {'phone': {$regex: ?1}}]}")
    List<Customer> searchByPattern(String shopId, String pattern);

    default List<Customer> searchCustomers(String shopId, String query) {
        return searchByPattern(shopId, java.util.regex.Pattern.quote(query));
    }
}
