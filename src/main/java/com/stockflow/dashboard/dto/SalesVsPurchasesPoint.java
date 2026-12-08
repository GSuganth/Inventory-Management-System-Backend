package com.stockflow.dashboard.dto;

import java.math.BigDecimal;
import java.time.LocalDate;

public record SalesVsPurchasesPoint(
        LocalDate date,
        BigDecimal salesRevenue,
        BigDecimal purchaseSpend,
        long salesOrderCount,
        long purchaseOrderCount
) {
}
