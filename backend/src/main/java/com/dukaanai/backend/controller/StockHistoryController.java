package com.dukaanai.backend.controller;

import com.dukaanai.backend.entity.InventoryTransaction;
import com.dukaanai.backend.entity.User;
import com.dukaanai.backend.repository.InventoryTransactionRepository;
import com.dukaanai.backend.repository.UserRepository;
import com.dukaanai.backend.security.UserPrincipal;
import lombok.RequiredArgsConstructor;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.bind.annotation.*;

import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.*;
import java.util.stream.Collectors;

@RestController
@RequiredArgsConstructor
public class StockHistoryController {
    private final InventoryTransactionRepository transactions;
    private final UserRepository users;

    public record Movement(String id, String type, BigDecimal quantity, BigDecimal quantityAfter,
                           String unit, String reason, LocalDateTime createdAt, String actor) {}

    @GetMapping("/api/products/{productId}/history")
    @Transactional(readOnly = true)
    public List<Movement> history(@AuthenticationPrincipal UserPrincipal principal, @PathVariable String productId) {
        var rows = transactions.findByShopIdAndProductIdOrderByCreatedAtDesc(principal.getShopId(), productId);
        var ids = rows.stream().map(InventoryTransaction::getActorId).filter(Objects::nonNull).collect(Collectors.toSet());
        Map<String, String> actors = new HashMap<>();
        for (User user : users.findAllById(ids)) actors.put(user.getId(), user.getFullName());
        return rows.stream().map(row -> new Movement(row.getId(), row.getType(), row.getQuantity(),
                row.getQuantityAfter(), row.getStockUnit(), row.getReason(), row.getCreatedAt(),
                actors.get(row.getActorId()))).toList();
    }
}
