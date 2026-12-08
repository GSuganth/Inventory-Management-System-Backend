package com.stockflow.sales.dto;

import com.stockflow.sales.entity.SalesOrderStatus;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.util.UUID;

public record SalesOrderSummaryResponse(
        UUID id,
        String soNumber,
        UUID customerId,
        String customerName,
        UUID warehouseId,
        String warehouseCode,
        String warehouseName,
        SalesOrderStatus status,
        LocalDate orderDate,
        Instant fulfilledAt,
        BigDecimal subtotal,
        BigDecimal taxAmount,
        BigDecimal totalAmount,
        String createdByName,
        Instant createdAt,
        Instant updatedAt
) {
}
