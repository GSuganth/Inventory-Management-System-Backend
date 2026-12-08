package com.stockflow.dashboard.dto;

import java.math.BigDecimal;

public record OrderStatusBreakdown(
        String status,
        long orderCount,
        BigDecimal totalAmount
) {
}
