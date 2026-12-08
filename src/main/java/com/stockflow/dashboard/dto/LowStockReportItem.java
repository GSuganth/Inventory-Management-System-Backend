package com.stockflow.dashboard.dto;

import java.math.BigDecimal;
import java.util.UUID;

public record LowStockReportItem(
        UUID inventoryId,
        UUID warehouseId,
        String warehouseCode,
        String warehouseName,
        UUID productId,
        String productSku,
        String productName,
        String categoryName,
        String unitOfMeasure,
        int quantityOnHand,
        int quantityReserved,
        int availableQuantity,
        int reorderLevel,
        int shortfall,
        BigDecimal unitCost,
        BigDecimal estimatedRestockCost
) {
}
