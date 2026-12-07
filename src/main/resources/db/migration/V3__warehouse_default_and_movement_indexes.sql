-- Ensure at most one default warehouse per organization and optimize movement history queries
CREATE UNIQUE INDEX uq_warehouses_org_default
    ON warehouses (organization_id)
    WHERE is_default = TRUE;

CREATE INDEX idx_stock_movements_org_wh_created
    ON stock_movements (organization_id, warehouse_id, created_at DESC);

CREATE INDEX idx_stock_movements_org_type_created
    ON stock_movements (organization_id, movement_type, created_at DESC);
