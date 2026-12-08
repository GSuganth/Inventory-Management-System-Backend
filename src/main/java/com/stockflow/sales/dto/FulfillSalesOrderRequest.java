package com.stockflow.sales.dto;

import jakarta.validation.Valid;

import java.util.List;

public record FulfillSalesOrderRequest(
        @Valid
        List<FulfillSalesOrderItemRequest> items
) {
}
