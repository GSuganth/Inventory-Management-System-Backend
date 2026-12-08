package com.stockflow.dashboard.dto;

import java.time.LocalDate;
import java.util.List;

public record TopSellingProductsReportResponse(
        LocalDate fromDate,
        LocalDate toDate,
        List<TopSellingProductItem> items
) {
}
