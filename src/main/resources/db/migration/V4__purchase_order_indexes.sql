CREATE INDEX idx_purchase_orders_org_warehouse
    ON purchase_orders (organization_id, warehouse_id, order_date DESC);
