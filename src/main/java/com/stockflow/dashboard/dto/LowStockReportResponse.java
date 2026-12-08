package com.stockflow.dashboard.dto;

import java.util.List;

public record LowStockReportResponse(
        long totalAlerts,
        long outOfStockCount,
        List<LowStockReportItem> items
) {
}
