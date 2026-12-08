package com.stockflow.dashboard.service;

import com.stockflow.common.exception.BusinessException;
import com.stockflow.dashboard.dto.DashboardSummaryResponse;
import com.stockflow.dashboard.dto.InventoryValuationItem;
import com.stockflow.dashboard.dto.InventoryValuationReportResponse;
import com.stockflow.dashboard.dto.LowStockReportItem;
import com.stockflow.dashboard.dto.LowStockReportResponse;
import com.stockflow.dashboard.dto.OrderStatusBreakdown;
import com.stockflow.dashboard.dto.SalesPurchaseSummaryReportResponse;
import com.stockflow.dashboard.dto.SalesVsPurchasesPoint;
import com.stockflow.dashboard.dto.StockDistributionResponse;
import com.stockflow.dashboard.dto.TopSellingProductsReportResponse;
import com.stockflow.dashboard.repository.DashboardQueryRepository;
import com.stockflow.inventory.dto.StockMovementResponse;
import com.stockflow.inventory.service.InventoryService;
import com.stockflow.security.TenantContext;
import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Sort;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.LocalDate;
import java.util.List;
import java.util.UUID;

@Service
@RequiredArgsConstructor
public class DashboardService {

    private final DashboardQueryRepository dashboardQueryRepository;
    private final InventoryService inventoryService;

    @Transactional(readOnly = true)
    public DashboardSummaryResponse getSummary(LocalDate fromDate, LocalDate toDate, UUID warehouseId) {
        UUID orgId = TenantContext.requireOrganizationId();
        DateRange range = resolveDateRange(fromDate, toDate, 30);

        long totalActiveProducts = dashboardQueryRepository.countActiveProducts(orgId);
        DashboardQueryRepository.InventoryAggregate invAgg =
                dashboardQueryRepository.summarizeInventory(orgId, warehouseId);

        BigDecimal salesRevenue = dashboardQueryRepository.sumOrderAmount(
                "sales_orders", orgId, range.from(), range.to(), warehouseId, "'DRAFT', 'CANCELLED'");
        BigDecimal purchaseSpend = dashboardQueryRepository.sumOrderAmount(
                "purchase_orders", orgId, range.from(), range.to(), warehouseId, "'DRAFT', 'CANCELLED'");

        long pendingPo = dashboardQueryRepository.countOrdersByStatuses(
                "purchase_orders", orgId, warehouseId, "'DRAFT', 'ORDERED', 'PARTIALLY_RECEIVED'");
        long pendingSo = dashboardQueryRepository.countOrdersByStatuses(
                "sales_orders", orgId, warehouseId, "'DRAFT', 'CONFIRMED', 'PARTIALLY_FULFILLED'");

        return new DashboardSummaryResponse(
                range.from(),
                range.to(),
                totalActiveProducts,
                invAgg.totalUnitsOnHand(),
                invAgg.totalValuation(),
                invAgg.lowStockCount(),
                salesRevenue,
                purchaseSpend,
                pendingPo,
                pendingSo,
                pendingPo + pendingSo
        );
    }

    @Transactional(readOnly = true)
    public List<SalesVsPurchasesPoint> getSalesVsPurchasesTrend(
            LocalDate fromDate, LocalDate toDate, UUID warehouseId) {
        UUID orgId = TenantContext.requireOrganizationId();
        DateRange range = resolveDateRange(fromDate, toDate, 30);
        return dashboardQueryRepository.fetchSalesVsPurchasesTrend(orgId, range.from(), range.to(), warehouseId);
    }

    @Transactional(readOnly = true)
    public StockDistributionResponse getStockDistribution(UUID warehouseId) {
        UUID orgId = TenantContext.requireOrganizationId();
        return new StockDistributionResponse(
                dashboardQueryRepository.fetchStockByWarehouse(orgId),
                dashboardQueryRepository.fetchStockByCategory(orgId, warehouseId)
        );
    }

    @Transactional(readOnly = true)
    public List<LowStockReportItem> getLowStockAlerts(UUID warehouseId, int limit) {
        UUID orgId = TenantContext.requireOrganizationId();
        int safeLimit = Math.min(Math.max(limit, 1), 100);
        return dashboardQueryRepository.fetchLowStockItems(orgId, warehouseId, null, safeLimit);
    }

    @Transactional(readOnly = true)
    public List<StockMovementResponse> getRecentMovements(UUID warehouseId, int limit) {
        int safeLimit = Math.min(Math.max(limit, 1), 50);
        return inventoryService.listMovements(
                        null,
                        warehouseId,
                        null,
                        null,
                        PageRequest.of(0, safeLimit, Sort.by(Sort.Direction.DESC, "createdAt")))
                .content();
    }

    @Transactional(readOnly = true)
    public InventoryValuationReportResponse getInventoryValuationReport(UUID warehouseId, UUID categoryId) {
        UUID orgId = TenantContext.requireOrganizationId();
        List<InventoryValuationItem> items =
                dashboardQueryRepository.fetchInventoryValuation(orgId, warehouseId, categoryId);

        long totalUnits = 0L;
        BigDecimal totalCost = BigDecimal.ZERO.setScale(2, RoundingMode.HALF_UP);
        BigDecimal totalRetail = BigDecimal.ZERO.setScale(2, RoundingMode.HALF_UP);
        for (InventoryValuationItem item : items) {
            totalUnits += item.quantityOnHand();
            totalCost = totalCost.add(item.costValuation());
            totalRetail = totalRetail.add(item.retailValuation());
        }

        return new InventoryValuationReportResponse(
                items.size(),
                totalUnits,
                totalCost,
                totalRetail,
                totalRetail.subtract(totalCost),
                items
        );
    }

    @Transactional(readOnly = true)
    public LowStockReportResponse getLowStockReport(UUID warehouseId, UUID categoryId) {
        UUID orgId = TenantContext.requireOrganizationId();
        List<LowStockReportItem> items =
                dashboardQueryRepository.fetchLowStockItems(orgId, warehouseId, categoryId, null);
        long outOfStockCount = items.stream().filter(i -> i.quantityOnHand() == 0).count();
        return new LowStockReportResponse(items.size(), outOfStockCount, items);
    }

    @Transactional(readOnly = true)
    public SalesPurchaseSummaryReportResponse getSalesPurchaseSummaryReport(
            LocalDate fromDate, LocalDate toDate, UUID warehouseId) {
        UUID orgId = TenantContext.requireOrganizationId();
        DateRange range = resolveDateRange(fromDate, toDate, 30);

        List<OrderStatusBreakdown> salesByStatus = dashboardQueryRepository.fetchOrderStatusBreakdown(
                "sales_orders", orgId, range.from(), range.to(), warehouseId);
        List<OrderStatusBreakdown> purchasesByStatus = dashboardQueryRepository.fetchOrderStatusBreakdown(
                "purchase_orders", orgId, range.from(), range.to(), warehouseId);

        long totalSalesOrders = salesByStatus.stream()
                .filter(s -> !s.status().equals("CANCELLED") && !s.status().equals("DRAFT"))
                .mapToLong(OrderStatusBreakdown::orderCount)
                .sum();
        BigDecimal totalSalesRevenue = salesByStatus.stream()
                .filter(s -> !s.status().equals("CANCELLED") && !s.status().equals("DRAFT"))
                .map(OrderStatusBreakdown::totalAmount)
                .reduce(BigDecimal.ZERO.setScale(2, RoundingMode.HALF_UP), BigDecimal::add);

        long totalPurchaseOrders = purchasesByStatus.stream()
                .filter(p -> !p.status().equals("CANCELLED") && !p.status().equals("DRAFT"))
                .mapToLong(OrderStatusBreakdown::orderCount)
                .sum();
        BigDecimal totalPurchaseSpend = purchasesByStatus.stream()
                .filter(p -> !p.status().equals("CANCELLED") && !p.status().equals("DRAFT"))
                .map(OrderStatusBreakdown::totalAmount)
                .reduce(BigDecimal.ZERO.setScale(2, RoundingMode.HALF_UP), BigDecimal::add);

        List<SalesVsPurchasesPoint> dailyTrend = dashboardQueryRepository.fetchSalesVsPurchasesTrend(
                orgId, range.from(), range.to(), warehouseId);

        return new SalesPurchaseSummaryReportResponse(
                range.from(),
                range.to(),
                totalSalesOrders,
                totalSalesRevenue,
                totalPurchaseOrders,
                totalPurchaseSpend,
                totalSalesRevenue.subtract(totalPurchaseSpend),
                salesByStatus,
                purchasesByStatus,
                dailyTrend
        );
    }

    @Transactional(readOnly = true)
    public TopSellingProductsReportResponse getTopSellingProductsReport(
            LocalDate fromDate, LocalDate toDate, UUID warehouseId, UUID categoryId, int limit) {
        UUID orgId = TenantContext.requireOrganizationId();
        DateRange range = resolveDateRange(fromDate, toDate, 30);
        int safeLimit = Math.min(Math.max(limit, 1), 100);
        return new TopSellingProductsReportResponse(
                range.from(),
                range.to(),
                dashboardQueryRepository.fetchTopSellingProducts(
                        orgId, range.from(), range.to(), warehouseId, categoryId, safeLimit)
        );
    }

    private static DateRange resolveDateRange(LocalDate fromDate, LocalDate toDate, int defaultDays) {
        LocalDate end = toDate != null ? toDate : LocalDate.now();
        LocalDate start = fromDate != null ? fromDate : end.minusDays(defaultDays - 1L);
        if (start.isAfter(end)) {
            throw new BusinessException("fromDate cannot be after toDate");
        }
        return new DateRange(start, end);
    }

    private record DateRange(LocalDate from, LocalDate to) {
    }
}
