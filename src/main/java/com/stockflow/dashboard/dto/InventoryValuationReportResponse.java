package com.stockflow.dashboard.dto;

import java.math.BigDecimal;
import java.util.List;

public record InventoryValuationReportResponse(
        long totalItems,
        long totalUnitsOnHand,
        BigDecimal totalCostValuation,
        BigDecimal totalRetailValuation,
        BigDecimal potentialMargin,
        List<InventoryValuationItem> items
) {
}
