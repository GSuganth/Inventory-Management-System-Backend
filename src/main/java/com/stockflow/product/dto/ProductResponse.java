package com.stockflow.product.dto;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.UUID;

public record ProductResponse(
        UUID id,
        UUID categoryId,
        String categoryName,
        String sku,
        String barcode,
        String name,
        String description,
        String unitOfMeasure,
        BigDecimal costPrice,
        BigDecimal sellingPrice,
        Integer defaultReorderLevel,
        boolean active,
        Long version,
        Instant createdAt,
        Instant updatedAt
) {
}
