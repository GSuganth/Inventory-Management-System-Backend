package com.stockflow.inventory.dto;

import com.stockflow.inventory.entity.MovementType;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

import java.util.UUID;

public record AdjustStockRequest(
        @NotNull(message = "Warehouse is required")
        UUID warehouseId,

        @NotNull(message = "Product is required")
        UUID productId,

        @NotNull(message = "Adjustment type is required")
        MovementType movementType,

        @NotNull(message = "Quantity is required")
        @Min(value = 1, message = "Quantity must be at least 1")
        Integer quantity,

        @Min(value = 0, message = "Reorder level must be zero or greater")
        Integer reorderLevel,

        @Size(max = 255, message = "Reason must not exceed 255 characters")
        String reason
) {
}
