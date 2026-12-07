package com.stockflow.inventory.dto;

import com.stockflow.inventory.entity.MovementType;
import com.stockflow.inventory.entity.ReferenceType;

import java.time.Instant;
import java.util.UUID;

public record StockMovementResponse(
        UUID id,
        UUID warehouseId,
        String warehouseCode,
        String warehouseName,
        UUID productId,
        String productSku,
        String productName,
        MovementType movementType,
        Integer quantityDelta,
        Integer quantityBefore,
        Integer quantityAfter,
        ReferenceType referenceType,
        UUID referenceId,
        String reason,
        UUID performedById,
        String performedByEmail,
        String performedByName,
        Instant createdAt
) {
}
