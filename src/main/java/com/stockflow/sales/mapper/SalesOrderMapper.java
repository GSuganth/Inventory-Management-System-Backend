package com.stockflow.sales.mapper;

import com.stockflow.sales.dto.SalesOrderDetailResponse;
import com.stockflow.sales.dto.SalesOrderItemResponse;
import com.stockflow.sales.dto.SalesOrderSummaryResponse;
import com.stockflow.sales.entity.SalesOrder;
import com.stockflow.sales.entity.SalesOrderItem;
import org.springframework.stereotype.Component;

@Component
public class SalesOrderMapper {

    public SalesOrderSummaryResponse toSummaryResponse(SalesOrder order) {
        return new SalesOrderSummaryResponse(
                order.getId(),
                order.getSoNumber(),
                order.getCustomer().getId(),
                order.getCustomer().getName(),
                order.getWarehouse().getId(),
                order.getWarehouse().getCode(),
                order.getWarehouse().getName(),
                order.getStatus(),
                order.getOrderDate(),
                order.getFulfilledAt(),
                order.getSubtotal(),
                order.getTaxAmount(),
                order.getTotalAmount(),
                order.getCreatedBy().getFullName(),
                order.getCreatedAt(),
                order.getUpdatedAt()
        );
    }

    public SalesOrderDetailResponse toDetailResponse(SalesOrder order) {
        return new SalesOrderDetailResponse(
                order.getId(),
                order.getSoNumber(),
                order.getCustomer().getId(),
                order.getCustomer().getName(),
                order.getWarehouse().getId(),
                order.getWarehouse().getCode(),
                order.getWarehouse().getName(),
                order.getStatus(),
                order.getOrderDate(),
                order.getFulfilledAt(),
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

    public SalesOrderItemResponse toItemResponse(SalesOrderItem item) {
        return new SalesOrderItemResponse(
                item.getId(),
                item.getProduct().getId(),
                item.getProduct().getSku(),
                item.getProduct().getName(),
                item.getProduct().getUnitOfMeasure(),
                item.getQuantityOrdered(),
                item.getQuantityFulfilled(),
                item.getRemainingQuantity(),
                item.getUnitPrice(),
                item.getLineTotal()
        );
    }
}
