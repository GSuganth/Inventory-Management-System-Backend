package com.stockflow.dashboard.repository;

import com.stockflow.dashboard.dto.InventoryValuationItem;
import com.stockflow.dashboard.dto.LowStockReportItem;
import com.stockflow.dashboard.dto.OrderStatusBreakdown;
import com.stockflow.dashboard.dto.SalesVsPurchasesPoint;
import com.stockflow.dashboard.dto.StockDistributionItem;
import com.stockflow.dashboard.dto.TopSellingProductItem;
import jakarta.persistence.EntityManager;
import jakarta.persistence.PersistenceContext;
import jakarta.persistence.Query;
import org.springframework.stereotype.Repository;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.sql.Date;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

@Repository
public class DashboardQueryRepository {

    @PersistenceContext
    private EntityManager entityManager;

    public long countActiveProducts(UUID orgId) {
        Object result = entityManager.createNativeQuery(
                        "SELECT COUNT(*) FROM products WHERE organization_id = :orgId AND is_active = TRUE")
                .setParameter("orgId", orgId)
                .getSingleResult();
        return toLong(result);
    }

    public InventoryAggregate summarizeInventory(UUID orgId, UUID warehouseId) {
        StringBuilder sql = new StringBuilder("""
                SELECT
                    COALESCE(SUM(i.quantity_on_hand), 0) AS total_units,
                    COALESCE(SUM(i.quantity_on_hand * p.cost_price), 0) AS total_valuation,
                    COALESCE(SUM(CASE WHEN i.quantity_on_hand <= i.reorder_level THEN 1 ELSE 0 END), 0) AS low_stock_count
                FROM inventory i
                JOIN products p ON p.id = i.product_id
                WHERE i.organization_id = :orgId
                """);
        if (warehouseId != null) {
            sql.append(" AND i.warehouse_id = :warehouseId");
        }
        Query query = entityManager.createNativeQuery(sql.toString()).setParameter("orgId", orgId);
        if (warehouseId != null) {
            query.setParameter("warehouseId", warehouseId);
        }
        Object[] row = (Object[]) query.getSingleResult();
        return new InventoryAggregate(
                toLong(row[0]),
                toBigDecimal(row[1]),
                toLong(row[2])
        );
    }

    public BigDecimal sumOrderAmount(
            String tableName, UUID orgId, LocalDate fromDate, LocalDate toDate, UUID warehouseId, String excludedStatuses) {
        StringBuilder sql = new StringBuilder("SELECT COALESCE(SUM(total_amount), 0) FROM ")
                .append(tableName)
                .append(" WHERE organization_id = :orgId AND status NOT IN (")
                .append(excludedStatuses)
                .append(")");
        if (fromDate != null) {
            sql.append(" AND order_date >= :fromDate");
        }
        if (toDate != null) {
            sql.append(" AND order_date <= :toDate");
        }
        if (warehouseId != null) {
            sql.append(" AND warehouse_id = :warehouseId");
        }

        Query query = entityManager.createNativeQuery(sql.toString()).setParameter("orgId", orgId);
        if (fromDate != null) query.setParameter("fromDate", fromDate);
        if (toDate != null) query.setParameter("toDate", toDate);
        if (warehouseId != null) query.setParameter("warehouseId", warehouseId);
        return toBigDecimal(query.getSingleResult());
    }

    public long countOrdersByStatuses(String tableName, UUID orgId, UUID warehouseId, String statusListSql) {
        StringBuilder sql = new StringBuilder("SELECT COUNT(*) FROM ")
                .append(tableName)
                .append(" WHERE organization_id = :orgId AND status IN (")
                .append(statusListSql)
                .append(")");
        if (warehouseId != null) {
            sql.append(" AND warehouse_id = :warehouseId");
        }
        Query query = entityManager.createNativeQuery(sql.toString()).setParameter("orgId", orgId);
        if (warehouseId != null) {
            query.setParameter("warehouseId", warehouseId);
        }
        return toLong(query.getSingleResult());
    }

    public List<SalesVsPurchasesPoint> fetchSalesVsPurchasesTrend(
            UUID orgId, LocalDate fromDate, LocalDate toDate, UUID warehouseId) {
        Map<LocalDate, DailyAccumulator> byDate = new LinkedHashMap<>();
        LocalDate cursor = fromDate;
        while (!cursor.isAfter(toDate)) {
            byDate.put(cursor, new DailyAccumulator());
            cursor = cursor.plusDays(1);
        }

        for (Object[] row : aggregateOrdersByDate("sales_orders", orgId, fromDate, toDate, warehouseId)) {
            LocalDate date = toLocalDate(row[0]);
            DailyAccumulator acc = byDate.computeIfAbsent(date, d -> new DailyAccumulator());
            acc.salesCount = toLong(row[1]);
            acc.salesRevenue = toBigDecimal(row[2]);
        }

        for (Object[] row : aggregateOrdersByDate("purchase_orders", orgId, fromDate, toDate, warehouseId)) {
            LocalDate date = toLocalDate(row[0]);
            DailyAccumulator acc = byDate.computeIfAbsent(date, d -> new DailyAccumulator());
            acc.purchaseCount = toLong(row[1]);
            acc.purchaseSpend = toBigDecimal(row[2]);
        }

        return byDate.entrySet().stream()
                .map(entry -> new SalesVsPurchasesPoint(
                        entry.getKey(),
                        entry.getValue().salesRevenue,
                        entry.getValue().purchaseSpend,
                        entry.getValue().salesCount,
                        entry.getValue().purchaseCount))
                .toList();
    }

    @SuppressWarnings("unchecked")
    private List<Object[]> aggregateOrdersByDate(
            String tableName, UUID orgId, LocalDate fromDate, LocalDate toDate, UUID warehouseId) {
        StringBuilder sql = new StringBuilder("SELECT order_date, COUNT(*), COALESCE(SUM(total_amount), 0) FROM ")
                .append(tableName)
                .append(" WHERE organization_id = :orgId AND status NOT IN ('DRAFT', 'CANCELLED')")
                .append(" AND order_date >= :fromDate AND order_date <= :toDate");
        if (warehouseId != null) {
            sql.append(" AND warehouse_id = :warehouseId");
        }
        sql.append(" GROUP BY order_date ORDER BY order_date ASC");

        Query query = entityManager.createNativeQuery(sql.toString())
                .setParameter("orgId", orgId)
                .setParameter("fromDate", fromDate)
                .setParameter("toDate", toDate);
        if (warehouseId != null) {
            query.setParameter("warehouseId", warehouseId);
        }
        return query.getResultList();
    }

    @SuppressWarnings("unchecked")
    public List<StockDistributionItem> fetchStockByWarehouse(UUID orgId) {
        String sql = """
                SELECT
                    w.id,
                    w.name,
                    w.code,
                    COUNT(DISTINCT i.product_id) AS sku_count,
                    COALESCE(SUM(i.quantity_on_hand), 0) AS total_units,
                    COALESCE(SUM(i.quantity_on_hand * p.cost_price), 0) AS valuation
                FROM warehouses w
                LEFT JOIN inventory i ON i.warehouse_id = w.id AND i.organization_id = :orgId
                LEFT JOIN products p ON p.id = i.product_id
                WHERE w.organization_id = :orgId AND w.is_active = TRUE
                GROUP BY w.id, w.name, w.code
                ORDER BY valuation DESC, w.name ASC
                """;
        List<Object[]> rows = entityManager.createNativeQuery(sql)
                .setParameter("orgId", orgId)
                .getResultList();

        List<StockDistributionItem> items = new ArrayList<>();
        for (Object[] r : rows) {
            items.add(new StockDistributionItem(
                    toUuid(r[0]),
                    (String) r[1],
                    (String) r[2],
                    toLong(r[3]),
                    toLong(r[4]),
                    toBigDecimal(r[5])
            ));
        }
        return items;
    }

    @SuppressWarnings("unchecked")
    public List<StockDistributionItem> fetchStockByCategory(UUID orgId, UUID warehouseId) {
        StringBuilder sql = new StringBuilder("""
                SELECT
                    c.id,
                    COALESCE(c.name, 'Uncategorized') AS category_name,
                    COUNT(DISTINCT i.product_id) AS sku_count,
                    COALESCE(SUM(i.quantity_on_hand), 0) AS total_units,
                    COALESCE(SUM(i.quantity_on_hand * p.cost_price), 0) AS valuation
                FROM inventory i
                JOIN products p ON p.id = i.product_id
                LEFT JOIN categories c ON c.id = p.category_id
                WHERE i.organization_id = :orgId
                """);
        if (warehouseId != null) {
            sql.append(" AND i.warehouse_id = :warehouseId");
        }
        sql.append(" GROUP BY c.id, COALESCE(c.name, 'Uncategorized') ORDER BY valuation DESC, category_name ASC");

        Query query = entityManager.createNativeQuery(sql.toString()).setParameter("orgId", orgId);
        if (warehouseId != null) {
            query.setParameter("warehouseId", warehouseId);
        }
        List<Object[]> rows = query.getResultList();
        List<StockDistributionItem> items = new ArrayList<>();
        for (Object[] r : rows) {
            items.add(new StockDistributionItem(
                    toUuid(r[0]),
                    (String) r[1],
                    null,
                    toLong(r[2]),
                    toLong(r[3]),
                    toBigDecimal(r[4])
            ));
        }
        return items;
    }

    @SuppressWarnings("unchecked")
    public List<LowStockReportItem> fetchLowStockItems(
            UUID orgId, UUID warehouseId, UUID categoryId, Integer limit) {
        StringBuilder sql = new StringBuilder("""
                SELECT
                    i.id,
                    w.id AS warehouse_id,
                    w.code AS warehouse_code,
                    w.name AS warehouse_name,
                    p.id AS product_id,
                    p.sku,
                    p.name AS product_name,
                    COALESCE(c.name, 'Uncategorized') AS category_name,
                    p.unit_of_measure,
                    i.quantity_on_hand,
                    i.quantity_reserved,
                    (i.quantity_on_hand - i.quantity_reserved) AS available_qty,
                    i.reorder_level,
                    GREATEST(0, i.reorder_level - i.quantity_on_hand) AS shortfall,
                    p.cost_price,
                    GREATEST(0, i.reorder_level - i.quantity_on_hand) * p.cost_price AS est_restock_cost
                FROM inventory i
                JOIN warehouses w ON w.id = i.warehouse_id
                JOIN products p ON p.id = i.product_id
                LEFT JOIN categories c ON c.id = p.category_id
                WHERE i.organization_id = :orgId
                  AND i.quantity_on_hand <= i.reorder_level
                """);
        if (warehouseId != null) {
            sql.append(" AND i.warehouse_id = :warehouseId");
        }
        if (categoryId != null) {
            sql.append(" AND p.category_id = :categoryId");
        }
        sql.append(" ORDER BY (i.reorder_level - i.quantity_on_hand) DESC, i.quantity_on_hand ASC, p.name ASC");
        if (limit != null && limit > 0) {
            sql.append(" LIMIT :limitVal");
        }

        Query query = entityManager.createNativeQuery(sql.toString()).setParameter("orgId", orgId);
        if (warehouseId != null) query.setParameter("warehouseId", warehouseId);
        if (categoryId != null) query.setParameter("categoryId", categoryId);
        if (limit != null && limit > 0) query.setParameter("limitVal", limit);

        List<Object[]> rows = query.getResultList();
        List<LowStockReportItem> result = new ArrayList<>();
        for (Object[] r : rows) {
            result.add(new LowStockReportItem(
                    toUuid(r[0]),
                    toUuid(r[1]),
                    (String) r[2],
                    (String) r[3],
                    toUuid(r[4]),
                    (String) r[5],
                    (String) r[6],
                    (String) r[7],
                    (String) r[8],
                    toInt(r[9]),
                    toInt(r[10]),
                    toInt(r[11]),
                    toInt(r[12]),
                    toInt(r[13]),
                    toBigDecimal(r[14]),
                    toBigDecimal(r[15])
            ));
        }
        return result;
    }

    @SuppressWarnings("unchecked")
    public List<InventoryValuationItem> fetchInventoryValuation(
            UUID orgId, UUID warehouseId, UUID categoryId) {
        StringBuilder sql = new StringBuilder("""
                SELECT
                    i.id,
                    w.id AS warehouse_id,
                    w.code AS warehouse_code,
                    w.name AS warehouse_name,
                    p.id AS product_id,
                    p.sku,
                    p.name AS product_name,
                    COALESCE(c.name, 'Uncategorized') AS category_name,
                    p.unit_of_measure,
                    i.quantity_on_hand,
                    i.quantity_reserved,
                    (i.quantity_on_hand - i.quantity_reserved) AS available_qty,
                    p.cost_price,
                    p.selling_price,
                    (i.quantity_on_hand * p.cost_price) AS cost_valuation,
                    (i.quantity_on_hand * p.selling_price) AS retail_valuation
                FROM inventory i
                JOIN warehouses w ON w.id = i.warehouse_id
                JOIN products p ON p.id = i.product_id
                LEFT JOIN categories c ON c.id = p.category_id
                WHERE i.organization_id = :orgId
                """);
        if (warehouseId != null) {
            sql.append(" AND i.warehouse_id = :warehouseId");
        }
        if (categoryId != null) {
            sql.append(" AND p.category_id = :categoryId");
        }
        sql.append(" ORDER BY cost_valuation DESC, p.name ASC");

        Query query = entityManager.createNativeQuery(sql.toString()).setParameter("orgId", orgId);
        if (warehouseId != null) query.setParameter("warehouseId", warehouseId);
        if (categoryId != null) query.setParameter("categoryId", categoryId);

        List<Object[]> rows = query.getResultList();
        List<InventoryValuationItem> result = new ArrayList<>();
        for (Object[] r : rows) {
            result.add(new InventoryValuationItem(
                    toUuid(r[0]),
                    toUuid(r[1]),
                    (String) r[2],
                    (String) r[3],
                    toUuid(r[4]),
                    (String) r[5],
                    (String) r[6],
                    (String) r[7],
                    (String) r[8],
                    toInt(r[9]),
                    toInt(r[10]),
                    toInt(r[11]),
                    toBigDecimal(r[12]),
                    toBigDecimal(r[13]),
                    toBigDecimal(r[14]),
                    toBigDecimal(r[15])
            ));
        }
        return result;
    }

    @SuppressWarnings("unchecked")
    public List<OrderStatusBreakdown> fetchOrderStatusBreakdown(
            String tableName, UUID orgId, LocalDate fromDate, LocalDate toDate, UUID warehouseId) {
        StringBuilder sql = new StringBuilder("SELECT status, COUNT(*), COALESCE(SUM(total_amount), 0) FROM ")
                .append(tableName)
                .append(" WHERE organization_id = :orgId AND order_date >= :fromDate AND order_date <= :toDate");
        if (warehouseId != null) {
            sql.append(" AND warehouse_id = :warehouseId");
        }
        sql.append(" GROUP BY status ORDER BY status ASC");

        Query query = entityManager.createNativeQuery(sql.toString())
                .setParameter("orgId", orgId)
                .setParameter("fromDate", fromDate)
                .setParameter("toDate", toDate);
        if (warehouseId != null) {
            query.setParameter("warehouseId", warehouseId);
        }

        List<Object[]> rows = query.getResultList();
        List<OrderStatusBreakdown> result = new ArrayList<>();
        for (Object[] r : rows) {
            result.add(new OrderStatusBreakdown(
                    (String) r[0],
                    toLong(r[1]),
                    toBigDecimal(r[2])
            ));
        }
        return result;
    }

    @SuppressWarnings("unchecked")
    public List<TopSellingProductItem> fetchTopSellingProducts(
            UUID orgId, LocalDate fromDate, LocalDate toDate, UUID warehouseId, UUID categoryId, int limit) {
        StringBuilder sql = new StringBuilder("""
                SELECT
                    p.id,
                    p.sku,
                    p.name,
                    COALESCE(c.name, 'Uncategorized') AS category_name,
                    p.unit_of_measure,
                    COUNT(DISTINCT so.id) AS order_count,
                    COALESCE(SUM(soi.quantity_ordered), 0) AS total_qty_ordered,
                    COALESCE(SUM(soi.quantity_fulfilled), 0) AS total_qty_fulfilled,
                    COALESCE(SUM(soi.line_total), 0) AS total_revenue
                FROM sales_order_items soi
                JOIN sales_orders so ON so.id = soi.sales_order_id
                JOIN products p ON p.id = soi.product_id
                LEFT JOIN categories c ON c.id = p.category_id
                WHERE so.organization_id = :orgId
                  AND so.status NOT IN ('DRAFT', 'CANCELLED')
                  AND so.order_date >= :fromDate
                  AND so.order_date <= :toDate
                """);
        if (warehouseId != null) {
            sql.append(" AND so.warehouse_id = :warehouseId");
        }
        if (categoryId != null) {
            sql.append(" AND p.category_id = :categoryId");
        }
        sql.append("""
                 GROUP BY p.id, p.sku, p.name, COALESCE(c.name, 'Uncategorized'), p.unit_of_measure
                 ORDER BY total_qty_ordered DESC, total_revenue DESC
                 LIMIT :limitVal
                """);

        Query query = entityManager.createNativeQuery(sql.toString())
                .setParameter("orgId", orgId)
                .setParameter("fromDate", fromDate)
                .setParameter("toDate", toDate)
                .setParameter("limitVal", limit);
        if (warehouseId != null) query.setParameter("warehouseId", warehouseId);
        if (categoryId != null) query.setParameter("categoryId", categoryId);

        List<Object[]> rows = query.getResultList();
        List<TopSellingProductItem> result = new ArrayList<>();
        for (Object[] r : rows) {
            result.add(new TopSellingProductItem(
                    toUuid(r[0]),
                    (String) r[1],
                    (String) r[2],
                    (String) r[3],
                    (String) r[4],
                    toLong(r[5]),
                    toLong(r[6]),
                    toLong(r[7]),
                    toBigDecimal(r[8])
            ));
        }
        return result;
    }

    private static BigDecimal toBigDecimal(Object val) {
        if (val == null) {
            return BigDecimal.ZERO.setScale(2, RoundingMode.HALF_UP);
        }
        if (val instanceof BigDecimal bd) {
            return bd.setScale(2, RoundingMode.HALF_UP);
        }
        if (val instanceof Number num) {
            return BigDecimal.valueOf(num.doubleValue()).setScale(2, RoundingMode.HALF_UP);
        }
        return new BigDecimal(val.toString()).setScale(2, RoundingMode.HALF_UP);
    }

    private static long toLong(Object val) {
        if (val == null) return 0L;
        if (val instanceof Number num) return num.longValue();
        return Long.parseLong(val.toString());
    }

    private static int toInt(Object val) {
        if (val == null) return 0;
        if (val instanceof Number num) return num.intValue();
        return Integer.parseInt(val.toString());
    }

    private static UUID toUuid(Object val) {
        if (val == null) return null;
        if (val instanceof UUID uuid) return uuid;
        return UUID.fromString(val.toString());
    }

    private static LocalDate toLocalDate(Object val) {
        if (val == null) return null;
        if (val instanceof LocalDate ld) return ld;
        if (val instanceof Date sqlDate) return sqlDate.toLocalDate();
        return LocalDate.parse(val.toString());
    }

    public record InventoryAggregate(long totalUnitsOnHand, BigDecimal totalValuation, long lowStockCount) {
    }

    private static final class DailyAccumulator {
        BigDecimal salesRevenue = BigDecimal.ZERO.setScale(2, RoundingMode.HALF_UP);
        BigDecimal purchaseSpend = BigDecimal.ZERO.setScale(2, RoundingMode.HALF_UP);
        long salesCount = 0L;
        long purchaseCount = 0L;
    }
}
