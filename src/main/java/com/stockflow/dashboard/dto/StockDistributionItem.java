package com.stockflow.dashboard.dto;

import java.math.BigDecimal;
import java.util.UUID;

public record StockDistributionItem(
        UUID id,
        String label,
        String code,
        long skuCount,
        long totalUnits,
        BigDecimal valuation
) {
}
