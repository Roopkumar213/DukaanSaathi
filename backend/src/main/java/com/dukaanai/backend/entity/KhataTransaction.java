package com.dukaanai.backend.entity;

import lombok.*;
import org.springframework.data.annotation.Id;
import org.springframework.data.mongodb.core.index.CompoundIndex;
import org.springframework.data.mongodb.core.mapping.Document;
import org.springframework.data.mongodb.core.mapping.Field;
import org.springframework.data.mongodb.core.mapping.FieldType;
import java.math.BigDecimal;
import java.time.LocalDateTime;

@Document("khata_transactions")
@CompoundIndex(def = "{'shopId': 1, 'createdAt': -1}")
@Getter
@Setter
@NoArgsConstructor
@AllArgsConstructor
@Builder
public class KhataTransaction {
    @Id
    private String id;

    private String shopId;

    private String customerId;
    private String saleId;

    private String type; // SALE, DEBIT (payment received), CREDIT (adjustment)

    @Field(targetType = FieldType.DECIMAL128)
    private BigDecimal amount;

    @Field(targetType = FieldType.DECIMAL128)
    private BigDecimal balanceAfter;

    private String note;

    @Builder.Default
    private LocalDateTime createdAt = LocalDateTime.now();
}
