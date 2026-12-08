package com.stockflow.dashboard.controller;

import com.stockflow.dashboard.dto.DashboardSummaryResponse;
import com.stockflow.dashboard.dto.LowStockReportItem;
import com.stockflow.dashboard.dto.SalesVsPurchasesPoint;
import com.stockflow.dashboard.dto.StockDistributionResponse;
import com.stockflow.dashboard.service.DashboardService;
import com.stockflow.inventory.dto.StockMovementResponse;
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
import java.util.List;
import java.util.UUID;

@RestController
@RequestMapping("/api/v1/dashboard")
@RequiredArgsConstructor
@Tag(name = "Dashboard", description = "Organization-scoped real-time KPIs, trends, alerts, and recent activity")
public class DashboardController {

    private final DashboardService dashboardService;

    @GetMapping("/summary")
    @Operation(summary = "Get summary KPIs for the active organization")
    public ResponseEntity<DashboardSummaryResponse> getSummary(
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate fromDate,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate toDate,
            @RequestParam(required = false) UUID warehouseId) {
        return ResponseEntity.ok(dashboardService.getSummary(fromDate, toDate, warehouseId));
    }

    @GetMapping("/trends")
    @Operation(summary = "Get daily Sales vs Purchases time-series trend")
    public ResponseEntity<List<SalesVsPurchasesPoint>> getTrends(
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate fromDate,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate toDate,
            @RequestParam(required = false) UUID warehouseId) {
        return ResponseEntity.ok(dashboardService.getSalesVsPurchasesTrend(fromDate, toDate, warehouseId));
    }

    @GetMapping("/stock-distribution")
    @Operation(summary = "Get stock valuation and units grouped by warehouse and category")
    public ResponseEntity<StockDistributionResponse> getStockDistribution(
            @RequestParam(required = false) UUID warehouseId) {
        return ResponseEntity.ok(dashboardService.getStockDistribution(warehouseId));
    }

    @GetMapping("/low-stock")
    @Operation(summary = "Get top low-stock alert items")
    public ResponseEntity<List<LowStockReportItem>> getLowStockAlerts(
            @RequestParam(required = false) UUID warehouseId,
            @RequestParam(defaultValue = "10") int limit) {
        return ResponseEntity.ok(dashboardService.getLowStockAlerts(warehouseId, limit));
    }

    @GetMapping("/recent-movements")
    @Operation(summary = "Get recent stock movement activity feed")
    public ResponseEntity<List<StockMovementResponse>> getRecentMovements(
            @RequestParam(required = false) UUID warehouseId,
            @RequestParam(defaultValue = "10") int limit) {
        return ResponseEntity.ok(dashboardService.getRecentMovements(warehouseId, limit));
    }
}
