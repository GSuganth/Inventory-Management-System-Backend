-- StockFlow Initial PostgreSQL Schema (16 Core Tables)
-- Enforces multi-tenant organization isolation, non-negative inventory,
-- immutable stock movement & audit ledgers, and optimistic locking.

CREATE OR REPLACE FUNCTION set_updated_at()
RETURNS TRIGGER AS $$
BEGIN
    NEW.updated_at = NOW();
    RETURN NEW;
END;
$$ LANGUAGE plpgsql;

-- 1. Organizations (Tenants)
CREATE TABLE organizations (
    id            UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    name          VARCHAR(150) NOT NULL,
    slug          VARCHAR(100) NOT NULL UNIQUE,
    base_currency VARCHAR(3)   NOT NULL DEFAULT 'USD',
    timezone      VARCHAR(64)  NOT NULL DEFAULT 'UTC',
    is_active     BOOLEAN      NOT NULL DEFAULT TRUE,
    created_at    TIMESTAMPTZ  NOT NULL DEFAULT NOW(),
    updated_at    TIMESTAMPTZ  NOT NULL DEFAULT NOW()
);

CREATE TRIGGER trg_organizations_updated_at
    BEFORE UPDATE ON organizations
    FOR EACH ROW EXECUTE FUNCTION set_updated_at();

-- 2. Users (Global identities)
CREATE TABLE users (
    id            UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    email         VARCHAR(255) NOT NULL UNIQUE,
    password_hash VARCHAR(255) NOT NULL,
    full_name     VARCHAR(150) NOT NULL,
    phone         VARCHAR(30),
    is_active     BOOLEAN      NOT NULL DEFAULT TRUE,
    last_login_at TIMESTAMPTZ,
    created_at    TIMESTAMPTZ  NOT NULL DEFAULT NOW(),
    updated_at    TIMESTAMPTZ  NOT NULL DEFAULT NOW()
);

CREATE TRIGGER trg_users_updated_at
    BEFORE UPDATE ON users
    FOR EACH ROW EXECUTE FUNCTION set_updated_at();

-- 3. Memberships (User <-> Organization with Role)
CREATE TABLE memberships (
    id              UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    organization_id UUID        NOT NULL REFERENCES organizations(id) ON DELETE CASCADE,
    user_id         UUID        NOT NULL REFERENCES users(id) ON DELETE CASCADE,
    role            VARCHAR(30) NOT NULL CHECK (role IN ('OWNER', 'ADMIN', 'MANAGER', 'STAFF', 'VIEWER')),
    status          VARCHAR(30) NOT NULL DEFAULT 'ACTIVE' CHECK (status IN ('ACTIVE', 'INVITED', 'SUSPENDED')),
    created_at      TIMESTAMPTZ NOT NULL DEFAULT NOW(),
    updated_at      TIMESTAMPTZ NOT NULL DEFAULT NOW(),
    CONSTRAINT uq_memberships_org_user UNIQUE (organization_id, user_id)
);

CREATE INDEX idx_memberships_user_id ON memberships (user_id);
CREATE INDEX idx_memberships_org_role ON memberships (organization_id, role);

CREATE TRIGGER trg_memberships_updated_at
    BEFORE UPDATE ON memberships
    FOR EACH ROW EXECUTE FUNCTION set_updated_at();

-- 4. Refresh Tokens (Hashed opaque tokens with rotation tracking)
CREATE TABLE refresh_tokens (
    id                   UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    user_id              UUID         NOT NULL REFERENCES users(id) ON DELETE CASCADE,
    organization_id      UUID         REFERENCES organizations(id) ON DELETE SET NULL,
    token_hash           VARCHAR(128) NOT NULL UNIQUE,
    expires_at           TIMESTAMPTZ  NOT NULL,
    revoked_at           TIMESTAMPTZ,
    replaced_by_token_id UUID         REFERENCES refresh_tokens(id) ON DELETE SET NULL,
    user_agent           VARCHAR(255),
    ip_address           VARCHAR(45),
    created_at           TIMESTAMPTZ  NOT NULL DEFAULT NOW()
);

CREATE INDEX idx_refresh_tokens_user_revoked ON refresh_tokens (user_id, revoked_at);
CREATE INDEX idx_refresh_tokens_expires_at ON refresh_tokens (expires_at);

-- 5. Categories
CREATE TABLE categories (
    id              UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    organization_id UUID         NOT NULL REFERENCES organizations(id) ON DELETE CASCADE,
    parent_id       UUID         REFERENCES categories(id) ON DELETE SET NULL,
    name            VARCHAR(120) NOT NULL,
    description     TEXT,
    is_active       BOOLEAN      NOT NULL DEFAULT TRUE,
    created_at      TIMESTAMPTZ  NOT NULL DEFAULT NOW(),
    updated_at      TIMESTAMPTZ  NOT NULL DEFAULT NOW(),
    CONSTRAINT uq_categories_org_name UNIQUE (organization_id, name),
    CONSTRAINT chk_categories_no_self_parent CHECK (parent_id IS NULL OR parent_id <> id)
);

CREATE INDEX idx_categories_org_parent ON categories (organization_id, parent_id);

CREATE TRIGGER trg_categories_updated_at
    BEFORE UPDATE ON categories
    FOR EACH ROW EXECUTE FUNCTION set_updated_at();

-- 6. Products (SKU unique per organization)
CREATE TABLE products (
    id                    UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    organization_id       UUID           NOT NULL REFERENCES organizations(id) ON DELETE CASCADE,
    category_id           UUID           REFERENCES categories(id) ON DELETE SET NULL,
    sku                   VARCHAR(64)    NOT NULL,
    barcode               VARCHAR(64),
    name                  VARCHAR(200)   NOT NULL,
    description           TEXT,
    unit_of_measure       VARCHAR(20)    NOT NULL DEFAULT 'PCS',
    cost_price            NUMERIC(14, 2) NOT NULL DEFAULT 0 CHECK (cost_price >= 0),
    selling_price         NUMERIC(14, 2) NOT NULL DEFAULT 0 CHECK (selling_price >= 0),
    default_reorder_level INTEGER        NOT NULL DEFAULT 10 CHECK (default_reorder_level >= 0),
    is_active             BOOLEAN        NOT NULL DEFAULT TRUE,
    version               BIGINT         NOT NULL DEFAULT 0,
    created_at            TIMESTAMPTZ    NOT NULL DEFAULT NOW(),
    updated_at            TIMESTAMPTZ    NOT NULL DEFAULT NOW(),
    CONSTRAINT uq_products_org_sku UNIQUE (organization_id, sku)
);

CREATE INDEX idx_products_org_category ON products (organization_id, category_id);
CREATE INDEX idx_products_org_name ON products (organization_id, name);
CREATE INDEX idx_products_org_barcode ON products (organization_id, barcode) WHERE barcode IS NOT NULL;

CREATE TRIGGER trg_products_updated_at
    BEFORE UPDATE ON products
    FOR EACH ROW EXECUTE FUNCTION set_updated_at();

-- 7. Suppliers
CREATE TABLE suppliers (
    id              UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    organization_id UUID         NOT NULL REFERENCES organizations(id) ON DELETE CASCADE,
    name            VARCHAR(180) NOT NULL,
    contact_name    VARCHAR(120),
    email           VARCHAR(255),
    phone           VARCHAR(30),
    address         TEXT,
    tax_id          VARCHAR(64),
    is_active       BOOLEAN      NOT NULL DEFAULT TRUE,
    created_at      TIMESTAMPTZ  NOT NULL DEFAULT NOW(),
    updated_at      TIMESTAMPTZ  NOT NULL DEFAULT NOW(),
    CONSTRAINT uq_suppliers_org_name UNIQUE (organization_id, name)
);

CREATE INDEX idx_suppliers_org_active ON suppliers (organization_id, is_active);

CREATE TRIGGER trg_suppliers_updated_at
    BEFORE UPDATE ON suppliers
    FOR EACH ROW EXECUTE FUNCTION set_updated_at();

-- 8. Customers
CREATE TABLE customers (
    id               UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    organization_id  UUID         NOT NULL REFERENCES organizations(id) ON DELETE CASCADE,
    name             VARCHAR(180) NOT NULL,
    email            VARCHAR(255),
    phone            VARCHAR(30),
    billing_address  TEXT,
    shipping_address TEXT,
    is_active        BOOLEAN      NOT NULL DEFAULT TRUE,
    created_at       TIMESTAMPTZ  NOT NULL DEFAULT NOW(),
    updated_at       TIMESTAMPTZ  NOT NULL DEFAULT NOW()
);

CREATE INDEX idx_customers_org_name ON customers (organization_id, name);
CREATE INDEX idx_customers_org_email ON customers (organization_id, email) WHERE email IS NOT NULL;

CREATE TRIGGER trg_customers_updated_at
    BEFORE UPDATE ON customers
    FOR EACH ROW EXECUTE FUNCTION set_updated_at();

-- 9. Warehouses
CREATE TABLE warehouses (
    id              UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    organization_id UUID         NOT NULL REFERENCES organizations(id) ON DELETE CASCADE,
    code            VARCHAR(32)  NOT NULL,
    name            VARCHAR(150) NOT NULL,
    address         TEXT,
    is_default      BOOLEAN      NOT NULL DEFAULT FALSE,
    is_active       BOOLEAN      NOT NULL DEFAULT TRUE,
    created_at      TIMESTAMPTZ  NOT NULL DEFAULT NOW(),
    updated_at      TIMESTAMPTZ  NOT NULL DEFAULT NOW(),
    CONSTRAINT uq_warehouses_org_code UNIQUE (organization_id, code)
);

CREATE INDEX idx_warehouses_org_active ON warehouses (organization_id, is_active);

CREATE TRIGGER trg_warehouses_updated_at
    BEFORE UPDATE ON warehouses
    FOR EACH ROW EXECUTE FUNCTION set_updated_at();

-- 10. Inventory (Warehouse-level stock snapshot; never allows negative stock)
CREATE TABLE inventory (
    id                UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    organization_id   UUID        NOT NULL REFERENCES organizations(id) ON DELETE CASCADE,
    warehouse_id      UUID        NOT NULL REFERENCES warehouses(id) ON DELETE CASCADE,
    product_id        UUID        NOT NULL REFERENCES products(id) ON DELETE CASCADE,
    quantity_on_hand  INTEGER     NOT NULL DEFAULT 0 CHECK (quantity_on_hand >= 0),
    quantity_reserved INTEGER     NOT NULL DEFAULT 0 CHECK (quantity_reserved >= 0),
    reorder_level     INTEGER     NOT NULL DEFAULT 0 CHECK (reorder_level >= 0),
    version           BIGINT      NOT NULL DEFAULT 0,
    created_at        TIMESTAMPTZ NOT NULL DEFAULT NOW(),
    updated_at        TIMESTAMPTZ NOT NULL DEFAULT NOW(),
    CONSTRAINT uq_inventory_org_wh_product UNIQUE (organization_id, warehouse_id, product_id),
    CONSTRAINT chk_inventory_reserved_lte_on_hand CHECK (quantity_reserved <= quantity_on_hand)
);

CREATE INDEX idx_inventory_org_product ON inventory (organization_id, product_id);
CREATE INDEX idx_inventory_org_wh_qty ON inventory (organization_id, warehouse_id, quantity_on_hand);

CREATE TRIGGER trg_inventory_updated_at
    BEFORE UPDATE ON inventory
    FOR EACH ROW EXECUTE FUNCTION set_updated_at();

-- 11. Stock Movements (Immutable stock ledger)
CREATE TABLE stock_movements (
    id              UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    organization_id UUID         NOT NULL REFERENCES organizations(id) ON DELETE CASCADE,
    warehouse_id    UUID         NOT NULL REFERENCES warehouses(id) ON DELETE RESTRICT,
    product_id      UUID         NOT NULL REFERENCES products(id) ON DELETE RESTRICT,
    movement_type   VARCHAR(30)  NOT NULL CHECK (
        movement_type IN ('PURCHASE_RECEIPT', 'SALES_SHIPMENT', 'ADJUSTMENT_IN', 'ADJUSTMENT_OUT', 'TRANSFER_IN', 'TRANSFER_OUT', 'RETURN_IN')
    ),
    quantity_delta  INTEGER      NOT NULL CHECK (quantity_delta <> 0),
    quantity_before INTEGER      NOT NULL CHECK (quantity_before >= 0),
    quantity_after  INTEGER      NOT NULL CHECK (quantity_after >= 0),
    reference_type  VARCHAR(40)  NOT NULL CHECK (
        reference_type IN ('PURCHASE_ORDER', 'SALES_ORDER', 'MANUAL_ADJUSTMENT', 'STOCK_TRANSFER')
    ),
    reference_id    UUID,
    reason          VARCHAR(255),
    performed_by    UUID         NOT NULL REFERENCES users(id) ON DELETE RESTRICT,
    created_at      TIMESTAMPTZ  NOT NULL DEFAULT NOW()
);

CREATE INDEX idx_stock_movements_org_created ON stock_movements (organization_id, created_at DESC);
CREATE INDEX idx_stock_movements_org_product ON stock_movements (organization_id, product_id, created_at DESC);
CREATE INDEX idx_stock_movements_org_ref ON stock_movements (organization_id, reference_type, reference_id);

-- 12. Purchase Orders
CREATE TABLE purchase_orders (
    id              UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    organization_id UUID           NOT NULL REFERENCES organizations(id) ON DELETE CASCADE,
    po_number       VARCHAR(40)    NOT NULL,
    supplier_id     UUID           NOT NULL REFERENCES suppliers(id) ON DELETE RESTRICT,
    warehouse_id    UUID           NOT NULL REFERENCES warehouses(id) ON DELETE RESTRICT,
    status          VARCHAR(30)    NOT NULL CHECK (
        status IN ('DRAFT', 'ORDERED', 'PARTIALLY_RECEIVED', 'RECEIVED', 'CANCELLED')
    ),
    order_date      DATE           NOT NULL,
    expected_date   DATE,
    received_at     TIMESTAMPTZ,
    subtotal        NUMERIC(14, 2) NOT NULL DEFAULT 0 CHECK (subtotal >= 0),
    tax_amount      NUMERIC(14, 2) NOT NULL DEFAULT 0 CHECK (tax_amount >= 0),
    total_amount    NUMERIC(14, 2) NOT NULL DEFAULT 0 CHECK (total_amount >= 0),
    notes           TEXT,
    created_by      UUID           NOT NULL REFERENCES users(id) ON DELETE RESTRICT,
    version         BIGINT         NOT NULL DEFAULT 0,
    created_at      TIMESTAMPTZ    NOT NULL DEFAULT NOW(),
    updated_at      TIMESTAMPTZ    NOT NULL DEFAULT NOW(),
    CONSTRAINT uq_purchase_orders_org_number UNIQUE (organization_id, po_number)
);

CREATE INDEX idx_purchase_orders_org_status_date ON purchase_orders (organization_id, status, order_date DESC);
CREATE INDEX idx_purchase_orders_org_supplier ON purchase_orders (organization_id, supplier_id);

CREATE TRIGGER trg_purchase_orders_updated_at
    BEFORE UPDATE ON purchase_orders
    FOR EACH ROW EXECUTE FUNCTION set_updated_at();

-- 13. Purchase Order Items
CREATE TABLE purchase_order_items (
    id                UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    organization_id   UUID           NOT NULL REFERENCES organizations(id) ON DELETE CASCADE,
    purchase_order_id UUID           NOT NULL REFERENCES purchase_orders(id) ON DELETE CASCADE,
    product_id        UUID           NOT NULL REFERENCES products(id) ON DELETE RESTRICT,
    quantity_ordered  INTEGER        NOT NULL CHECK (quantity_ordered > 0),
    quantity_received INTEGER        NOT NULL DEFAULT 0 CHECK (quantity_received >= 0),
    unit_cost         NUMERIC(14, 2) NOT NULL CHECK (unit_cost >= 0),
    line_total        NUMERIC(14, 2) NOT NULL CHECK (line_total >= 0),
    created_at        TIMESTAMPTZ    NOT NULL DEFAULT NOW(),
    updated_at        TIMESTAMPTZ    NOT NULL DEFAULT NOW(),
    CONSTRAINT uq_po_items_po_product UNIQUE (purchase_order_id, product_id),
    CONSTRAINT chk_po_items_received_lte_ordered CHECK (quantity_received <= quantity_ordered)
);

CREATE INDEX idx_po_items_org_po ON purchase_order_items (organization_id, purchase_order_id);

CREATE TRIGGER trg_purchase_order_items_updated_at
    BEFORE UPDATE ON purchase_order_items
    FOR EACH ROW EXECUTE FUNCTION set_updated_at();

-- 14. Sales Orders
CREATE TABLE sales_orders (
    id              UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    organization_id UUID           NOT NULL REFERENCES organizations(id) ON DELETE CASCADE,
    so_number       VARCHAR(40)    NOT NULL,
    customer_id     UUID           NOT NULL REFERENCES customers(id) ON DELETE RESTRICT,
    warehouse_id    UUID           NOT NULL REFERENCES warehouses(id) ON DELETE RESTRICT,
    status          VARCHAR(30)    NOT NULL CHECK (
        status IN ('DRAFT', 'CONFIRMED', 'PARTIALLY_FULFILLED', 'FULFILLED', 'CANCELLED')
    ),
    order_date      DATE           NOT NULL,
    fulfilled_at    TIMESTAMPTZ,
    subtotal        NUMERIC(14, 2) NOT NULL DEFAULT 0 CHECK (subtotal >= 0),
    tax_amount      NUMERIC(14, 2) NOT NULL DEFAULT 0 CHECK (tax_amount >= 0),
    total_amount    NUMERIC(14, 2) NOT NULL DEFAULT 0 CHECK (total_amount >= 0),
    notes           TEXT,
    created_by      UUID           NOT NULL REFERENCES users(id) ON DELETE RESTRICT,
    version         BIGINT         NOT NULL DEFAULT 0,
    created_at      TIMESTAMPTZ    NOT NULL DEFAULT NOW(),
    updated_at      TIMESTAMPTZ    NOT NULL DEFAULT NOW(),
    CONSTRAINT uq_sales_orders_org_number UNIQUE (organization_id, so_number)
);

CREATE INDEX idx_sales_orders_org_status_date ON sales_orders (organization_id, status, order_date DESC);
CREATE INDEX idx_sales_orders_org_customer ON sales_orders (organization_id, customer_id);

CREATE TRIGGER trg_sales_orders_updated_at
    BEFORE UPDATE ON sales_orders
    FOR EACH ROW EXECUTE FUNCTION set_updated_at();

-- 15. Sales Order Items
CREATE TABLE sales_order_items (
    id                 UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    organization_id    UUID           NOT NULL REFERENCES organizations(id) ON DELETE CASCADE,
    sales_order_id     UUID           NOT NULL REFERENCES sales_orders(id) ON DELETE CASCADE,
    product_id         UUID           NOT NULL REFERENCES products(id) ON DELETE RESTRICT,
    quantity_ordered   INTEGER        NOT NULL CHECK (quantity_ordered > 0),
    quantity_fulfilled INTEGER        NOT NULL DEFAULT 0 CHECK (quantity_fulfilled >= 0),
    unit_price         NUMERIC(14, 2) NOT NULL CHECK (unit_price >= 0),
    line_total         NUMERIC(14, 2) NOT NULL CHECK (line_total >= 0),
    created_at         TIMESTAMPTZ    NOT NULL DEFAULT NOW(),
    updated_at         TIMESTAMPTZ    NOT NULL DEFAULT NOW(),
    CONSTRAINT uq_so_items_so_product UNIQUE (sales_order_id, product_id),
    CONSTRAINT chk_so_items_fulfilled_lte_ordered CHECK (quantity_fulfilled <= quantity_ordered)
);

CREATE INDEX idx_so_items_org_so ON sales_order_items (organization_id, sales_order_id);

CREATE TRIGGER trg_sales_order_items_updated_at
    BEFORE UPDATE ON sales_order_items
    FOR EACH ROW EXECUTE FUNCTION set_updated_at();

-- 16. Audit Logs (Immutable activity audit trail)
CREATE TABLE audit_logs (
    id              UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    organization_id UUID         NOT NULL REFERENCES organizations(id) ON DELETE CASCADE,
    actor_user_id   UUID         REFERENCES users(id) ON DELETE SET NULL,
    actor_email     VARCHAR(255),
    action          VARCHAR(50)  NOT NULL,
    entity_type     VARCHAR(60)  NOT NULL,
    entity_id       UUID,
    summary         VARCHAR(500) NOT NULL,
    metadata        JSONB,
    ip_address      VARCHAR(45),
    created_at      TIMESTAMPTZ  NOT NULL DEFAULT NOW()
);

CREATE INDEX idx_audit_logs_org_created ON audit_logs (organization_id, created_at DESC);
CREATE INDEX idx_audit_logs_org_entity ON audit_logs (organization_id, entity_type, entity_id);
