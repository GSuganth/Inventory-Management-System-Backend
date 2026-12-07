package com.stockflow.purchase.dto;

import com.stockflow.purchase.entity.PurchaseOrderStatus;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.util.UUID;

public record PurchaseOrderSummaryResponse(
        UUID id,
        String poNumber,
        UUID supplierId,
        String supplierName,
        UUID warehouseId,
        String warehouseCode,
        String warehouseName,
        PurchaseOrderStatus status,
        LocalDate orderDate,
        LocalDate expectedDate,
        Instant receivedAt,
        BigDecimal subtotal,
        BigDecimal taxAmount,
        BigDecimal totalAmount,
        String createdByName,
        Instant createdAt,
        Instant updatedAt
) {
}
