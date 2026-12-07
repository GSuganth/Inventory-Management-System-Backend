package com.stockflow.inventory.dto;

import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

import java.util.UUID;

public record TransferStockRequest(
        @NotNull(message = "Source warehouse is required")
        UUID sourceWarehouseId,

        @NotNull(message = "Destination warehouse is required")
        UUID destinationWarehouseId,

        @NotNull(message = "Product is required")
        UUID productId,

        @NotNull(message = "Quantity is required")
        @Min(value = 1, message = "Quantity must be at least 1")
        Integer quantity,

        @Size(max = 255, message = "Reason must not exceed 255 characters")
        String reason
) {
}
