package com.stockflow.purchase.dto;

import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotNull;

import java.util.UUID;

public record ReceivePurchaseOrderItemRequest(
        @NotNull(message = "Order item ID is required")
        UUID itemId,

        @NotNull(message = "Quantity to receive is required")
        @Min(value = 1, message = "Quantity to receive must be at least 1")
        Integer quantityToReceive
) {
}
