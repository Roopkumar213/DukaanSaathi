package com.dukaanai.backend.entity;

import lombok.*;
import org.springframework.data.annotation.Id;
import org.springframework.data.annotation.LastModifiedDate;
import org.springframework.data.mongodb.core.index.CompoundIndex;
import org.springframework.data.mongodb.core.mapping.Document;
import org.springframework.data.mongodb.core.mapping.Field;
import org.springframework.data.mongodb.core.mapping.FieldType;
import java.math.BigDecimal;
import java.time.LocalDateTime;

@Document("products")
@CompoundIndex(def = "{'shopId': 1, 'name': 1}", unique = true)
@Getter
@Setter
@NoArgsConstructor
@AllArgsConstructor
@Builder
public class Product {
    @Id
    private String id;

    private String shopId;

    private String name;

    @Builder.Default
    private String category = "General";

    @Builder.Default
    @Field(targetType = FieldType.DECIMAL128)
    private BigDecimal quantity = BigDecimal.ZERO;

    @Builder.Default
    private String unit = "kg";

    @Builder.Default
    @Field(targetType = FieldType.DECIMAL128)
    private BigDecimal price = BigDecimal.ZERO;

    @Builder.Default
    @Field(targetType = FieldType.DECIMAL128)
    private BigDecimal minStock = new BigDecimal("5.00");

    @Builder.Default
    private LocalDateTime createdAt = LocalDateTime.now();

    @Builder.Default
    @LastModifiedDate
    private LocalDateTime updatedAt = LocalDateTime.now();
}
