package com.stockflow.sales.dto;

import java.math.BigDecimal;
import java.util.UUID;

public record SalesOrderItemResponse(
        UUID id,
        UUID productId,
        String productSku,
        String productName,
        String unitOfMeasure,
        Integer quantityOrdered,
        Integer quantityFulfilled,
        Integer remainingQuantity,
        BigDecimal unitPrice,
        BigDecimal lineTotal
) {
}
