package com.stockflow.purchase.dto;

import jakarta.validation.Valid;

import java.util.List;

public record ReceivePurchaseOrderRequest(
        @Valid
        List<ReceivePurchaseOrderItemRequest> items
) {
}
