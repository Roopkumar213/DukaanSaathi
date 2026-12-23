package com.dukaanai.backend.entity;

import lombok.*;
import org.springframework.data.mongodb.core.mapping.Field;
import org.springframework.data.mongodb.core.mapping.FieldType;
import java.math.BigDecimal;

@Getter
@Setter
@NoArgsConstructor
@AllArgsConstructor
@Builder
public class SaleItem {
    @Builder.Default
    private String id = java.util.UUID.randomUUID().toString();

    private String productId;

    private String productName;

    @Builder.Default
    @Field(targetType = FieldType.DECIMAL128)
    private BigDecimal quantity = BigDecimal.ONE;

    @Builder.Default
    private String unit = "kg";

    @Builder.Default
    @Field(targetType = FieldType.DECIMAL128)
    private BigDecimal unitPrice = BigDecimal.ZERO;

    @Builder.Default
    @Field(targetType = FieldType.DECIMAL128)
    private BigDecimal totalPrice = BigDecimal.ZERO;
}
