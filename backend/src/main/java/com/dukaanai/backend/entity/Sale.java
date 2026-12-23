package com.dukaanai.backend.entity;

import lombok.*;
import org.springframework.data.annotation.Id;
import org.springframework.data.mongodb.core.index.CompoundIndex;
import org.springframework.data.mongodb.core.mapping.Document;
import org.springframework.data.mongodb.core.mapping.Field;
import org.springframework.data.mongodb.core.mapping.FieldType;
import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;

@Document("sales")
@CompoundIndex(def = "{'shopId': 1, 'createdAt': -1}")
@Getter
@Setter
@NoArgsConstructor
@AllArgsConstructor
@Builder
public class Sale {
    @Id
    private String id;

    private String shopId;

    private String customerId;

    private String customerName;

    @Builder.Default
    @Field(targetType = FieldType.DECIMAL128)
    private BigDecimal totalAmount = BigDecimal.ZERO;

    @Builder.Default
    @Field(targetType = FieldType.DECIMAL128)
    private BigDecimal receivedAmount = BigDecimal.ZERO;

    @Builder.Default
    @Field(targetType = FieldType.DECIMAL128)
    private BigDecimal outstandingAmount = BigDecimal.ZERO;

    @Builder.Default
    private String paymentMode = "CASH"; // CASH, UPI, KHATA, SPLIT

    @Builder.Default
    private String status = "PAID"; // PAID, PARTIAL, CREDIT

    private String rawInput;

    @Builder.Default
    private List<SaleItem> items = new ArrayList<>();

    @Builder.Default
    private LocalDateTime createdAt = LocalDateTime.now();

    public void addItem(SaleItem item) {
        items.add(item);
    }
}
