package com.dukaanai.backend.entity;

import lombok.*;
import org.springframework.data.annotation.Id;
import org.springframework.data.mongodb.core.index.CompoundIndex;
import org.springframework.data.mongodb.core.mapping.Document;
import org.springframework.data.mongodb.core.mapping.Field;
import org.springframework.data.mongodb.core.mapping.FieldType;
import java.math.BigDecimal;
import java.time.LocalDateTime;

@Document("payments")
@CompoundIndex(def = "{'shopId': 1, 'providerTransactionId': 1}", unique = true,
        partialFilter = "{'providerTransactionId': {$type: 'string'}}")
@CompoundIndex(def = "{'shopId': 1, 'createdAt': -1}")
@Getter
@Setter
@NoArgsConstructor
@AllArgsConstructor
@Builder
public class Payment {
    @Id
    private String id;

    private String shopId;

    private String customerId;

    private String customerName;

    private String saleId;

    @Field(targetType = FieldType.DECIMAL128)
    private BigDecimal amount;

    @Builder.Default
    private String paymentMode = "CASH";

    private String providerTransactionId;

    @Builder.Default
    private String verificationStatus = "UNVERIFIED";

    private String note;

    @Builder.Default
    private LocalDateTime createdAt = LocalDateTime.now();
}
