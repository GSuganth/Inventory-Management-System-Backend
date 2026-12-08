package com.stockflow.dashboard.dto;

import java.util.List;

public record StockDistributionResponse(
        List<StockDistributionItem> byWarehouse,
        List<StockDistributionItem> byCategory
) {
}
