package com.stockflow.dashboard.dto;

import java.math.BigDecimal;
import java.util.UUID;

public record InventoryValuationItem(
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
        BigDecimal unitCost,
        BigDecimal sellingPrice,
        BigDecimal costValuation,
        BigDecimal retailValuation
) {
}
