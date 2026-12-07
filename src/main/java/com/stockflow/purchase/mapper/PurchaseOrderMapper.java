package com.stockflow.purchase.mapper;

import com.stockflow.purchase.dto.PurchaseOrderDetailResponse;
import com.stockflow.purchase.dto.PurchaseOrderItemResponse;
import com.stockflow.purchase.dto.PurchaseOrderSummaryResponse;
import com.stockflow.purchase.entity.PurchaseOrder;
import com.stockflow.purchase.entity.PurchaseOrderItem;
import org.springframework.stereotype.Component;

@Component
public class PurchaseOrderMapper {

    public PurchaseOrderSummaryResponse toSummaryResponse(PurchaseOrder order) {
        return new PurchaseOrderSummaryResponse(
                order.getId(),
                order.getPoNumber(),
                order.getSupplier().getId(),
                order.getSupplier().getName(),
                order.getWarehouse().getId(),
                order.getWarehouse().getCode(),
                order.getWarehouse().getName(),
                order.getStatus(),
                order.getOrderDate(),
                order.getExpectedDate(),
                order.getReceivedAt(),
                order.getSubtotal(),
                order.getTaxAmount(),
                order.getTotalAmount(),
                order.getCreatedBy().getFullName(),
                order.getCreatedAt(),
                order.getUpdatedAt()
        );
    }

    public PurchaseOrderDetailResponse toDetailResponse(PurchaseOrder order) {
        return new PurchaseOrderDetailResponse(
                order.getId(),
                order.getPoNumber(),
                order.getSupplier().getId(),
                order.getSupplier().getName(),
                order.getWarehouse().getId(),
                order.getWarehouse().getCode(),
                order.getWarehouse().getName(),
                order.getStatus(),
                order.getOrderDate(),
                order.getExpectedDate(),
                order.getReceivedAt(),
                order.getSubtotal(),
                order.getTaxAmount(),
                order.getTotalAmount(),
                order.getNotes(),
                order.getCreatedBy().getId(),
                order.getCreatedBy().getFullName(),
                order.getVersion(),
                order.getCreatedAt(),
                order.getUpdatedAt(),
                order.getItems().stream().map(this::toItemResponse).toList()
        );
    }

    public PurchaseOrderItemResponse toItemResponse(PurchaseOrderItem item) {
        return new PurchaseOrderItemResponse(
                item.getId(),
                item.getProduct().getId(),
                item.getProduct().getSku(),
                item.getProduct().getName(),
                item.getProduct().getUnitOfMeasure(),
                item.getQuantityOrdered(),
                item.getQuantityReceived(),
                item.getRemainingQuantity(),
                item.getUnitCost(),
                item.getLineTotal()
        );
    }
}
