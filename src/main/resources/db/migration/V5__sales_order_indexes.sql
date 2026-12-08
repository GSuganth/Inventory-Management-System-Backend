CREATE INDEX idx_sales_orders_org_warehouse
    ON sales_orders (organization_id, warehouse_id, order_date DESC);
