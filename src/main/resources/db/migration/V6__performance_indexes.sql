-- Phase 12: Performance indexes for high-traffic filter, join, and default sort queries
CREATE INDEX idx_memberships_org_status_created
    ON memberships (organization_id, status, created_at DESC);

CREATE INDEX idx_products_org_active_created
    ON products (organization_id, is_active, created_at DESC);

CREATE INDEX idx_inventory_org_updated
    ON inventory (organization_id, updated_at DESC);

CREATE INDEX idx_po_items_org_product
    ON purchase_order_items (organization_id, product_id);

CREATE INDEX idx_so_items_org_product
    ON sales_order_items (organization_id, product_id);
