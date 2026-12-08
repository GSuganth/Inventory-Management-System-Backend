package com.stockflow.sales.dto;

import jakarta.validation.Valid;
import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;
import java.util.UUID;

public record CreateSalesOrderRequest(
        @Size(max = 40, message = "SO number must not exceed 40 characters")
        String soNumber,

        @NotNull(message = "Customer is required")
        UUID customerId,

        @NotNull(message = "Source warehouse is required")
        UUID warehouseId,

        @NotNull(message = "Order date is required")
        LocalDate orderDate,

        @DecimalMin(value = "0.00", message = "Tax amount must be zero or greater")
        BigDecimal taxAmount,

        @Size(max = 4000, message = "Notes must not exceed 4000 characters")
        String notes,

        Boolean confirmOrder,

        @NotEmpty(message = "At least one line item is required")
        @Valid
        List<SalesOrderItemRequest> items
) {
}
