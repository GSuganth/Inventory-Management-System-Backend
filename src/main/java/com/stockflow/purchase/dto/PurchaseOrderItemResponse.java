package com.stockflow.purchase.dto;

import java.math.BigDecimal;
import java.util.UUID;

public record PurchaseOrderItemResponse(
        UUID id,
        UUID productId,
        String productSku,
        String productName,
        String unitOfMeasure,
        Integer quantityOrdered,
        Integer quantityReceived,
        Integer remainingQuantity,
        BigDecimal unitCost,
        BigDecimal lineTotal
) {
}
