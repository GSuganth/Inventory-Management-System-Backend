package com.stockflow.sales.dto;

import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotNull;

import java.util.UUID;

public record FulfillSalesOrderItemRequest(
        @NotNull(message = "Order item ID is required")
        UUID itemId,

        @NotNull(message = "Quantity to fulfill is required")
        @Min(value = 1, message = "Quantity to fulfill must be at least 1")
        Integer quantityToFulfill
) {
}
