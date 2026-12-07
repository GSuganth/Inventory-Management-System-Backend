package com.stockflow.purchase.dto;

import jakarta.validation.Valid;
import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;
import java.util.UUID;

public record CreatePurchaseOrderRequest(
        @Size(max = 40, message = "PO number must not exceed 40 characters")
        String poNumber,

        @NotNull(message = "Supplier is required")
        UUID supplierId,

        @NotNull(message = "Destination warehouse is required")
        UUID warehouseId,

        @NotNull(message = "Order date is required")
        LocalDate orderDate,

        LocalDate expectedDate,

        @DecimalMin(value = "0.00", message = "Tax amount must be zero or greater")
        BigDecimal taxAmount,

        @Size(max = 4000, message = "Notes must not exceed 4000 characters")
        String notes,

        Boolean submitOrder,

        @NotEmpty(message = "At least one line item is required")
        @Valid
        List<PurchaseOrderItemRequest> items
) {
}
