package com.stockflow.purchase.dto;

import com.stockflow.purchase.entity.PurchaseOrderStatus;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.UUID;

public record PurchaseOrderDetailResponse(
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
        String notes,
        UUID createdById,
        String createdByName,
        Long version,
        Instant createdAt,
        Instant updatedAt,
        List<PurchaseOrderItemResponse> items
) {
}
