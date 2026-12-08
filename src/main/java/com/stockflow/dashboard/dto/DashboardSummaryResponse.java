package com.stockflow.dashboard.dto;

import java.math.BigDecimal;
import java.time.LocalDate;

public record DashboardSummaryResponse(
        LocalDate fromDate,
        LocalDate toDate,
        long totalActiveProducts,
        long totalUnitsOnHand,
        BigDecimal totalInventoryValuation,
        long lowStockItemCount,
        BigDecimal totalSalesRevenue,
        BigDecimal totalPurchaseSpend,
        long pendingPurchaseOrders,
        long pendingSalesOrders,
        long pendingOrdersCount
) {
}
