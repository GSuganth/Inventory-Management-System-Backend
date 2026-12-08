package com.stockflow.dashboard.controller;

import com.stockflow.dashboard.dto.InventoryValuationReportResponse;
import com.stockflow.dashboard.dto.LowStockReportResponse;
import com.stockflow.dashboard.dto.SalesPurchaseSummaryReportResponse;
import com.stockflow.dashboard.dto.TopSellingProductsReportResponse;
import com.stockflow.dashboard.service.DashboardService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import lombok.RequiredArgsConstructor;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.time.LocalDate;
import java.util.UUID;

@RestController
@RequestMapping("/api/v1/reports")
@RequiredArgsConstructor
@Tag(name = "Reports", description = "Organization-scoped analytical reports for valuation, low stock, orders, and top products")
public class ReportController {

    private final DashboardService dashboardService;

    @GetMapping("/inventory-valuation")
    @Operation(summary = "Generate inventory cost and retail valuation report")
    public ResponseEntity<InventoryValuationReportResponse> getInventoryValuation(
            @RequestParam(required = false) UUID warehouseId,
            @RequestParam(required = false) UUID categoryId) {
        return ResponseEntity.ok(dashboardService.getInventoryValuationReport(warehouseId, categoryId));
    }

    @GetMapping("/low-stock")
    @Operation(summary = "Generate low-stock and reorder shortfall report")
    public ResponseEntity<LowStockReportResponse> getLowStockReport(
            @RequestParam(required = false) UUID warehouseId,
            @RequestParam(required = false) UUID categoryId) {
        return ResponseEntity.ok(dashboardService.getLowStockReport(warehouseId, categoryId));
    }

    @GetMapping("/sales-purchase-summary")
    @Operation(summary = "Generate sales vs purchase summary report with status breakdowns")
    public ResponseEntity<SalesPurchaseSummaryReportResponse> getSalesPurchaseSummary(
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate fromDate,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate toDate,
            @RequestParam(required = false) UUID warehouseId) {
        return ResponseEntity.ok(dashboardService.getSalesPurchaseSummaryReport(fromDate, toDate, warehouseId));
    }

    @GetMapping("/top-selling-products")
    @Operation(summary = "Generate top-selling products report")
    public ResponseEntity<TopSellingProductsReportResponse> getTopSellingProducts(
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate fromDate,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate toDate,
            @RequestParam(required = false) UUID warehouseId,
            @RequestParam(required = false) UUID categoryId,
            @RequestParam(defaultValue = "20") int limit) {
        return ResponseEntity.ok(dashboardService.getTopSellingProductsReport(
                fromDate, toDate, warehouseId, categoryId, limit));
    }
}
