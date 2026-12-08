package com.stockflow.dashboard.dto;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;

public record SalesPurchaseSummaryReportResponse(
        LocalDate fromDate,
        LocalDate toDate,
        long totalSalesOrders,
        BigDecimal totalSalesRevenue,
        long totalPurchaseOrders,
        BigDecimal totalPurchaseSpend,
        BigDecimal netCashFlow,
        List<OrderStatusBreakdown> salesByStatus,
        List<OrderStatusBreakdown> purchasesByStatus,
        List<SalesVsPurchasesPoint> dailyTrend
) {
}
