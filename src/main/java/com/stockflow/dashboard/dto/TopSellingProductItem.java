package com.stockflow.dashboard.dto;

import java.math.BigDecimal;
import java.util.UUID;

public record TopSellingProductItem(
        UUID productId,
        String productSku,
        String productName,
        String categoryName,
        String unitOfMeasure,
        long orderCount,
        long totalQuantityOrdered,
        long totalQuantityFulfilled,
        BigDecimal totalRevenue
) {
}
