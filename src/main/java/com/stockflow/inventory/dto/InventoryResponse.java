package com.stockflow.inventory.dto;

import java.time.Instant;
import java.util.UUID;

public record InventoryResponse(
        UUID id,
        UUID warehouseId,
        String warehouseCode,
        String warehouseName,
        UUID productId,
        String productSku,
        String productName,
        String unitOfMeasure,
        Integer quantityOnHand,
        Integer quantityReserved,
        Integer availableQuantity,
        Integer reorderLevel,
        boolean lowStock,
        Long version,
        Instant updatedAt
) {
}
