-- Enforce case-insensitive email uniqueness per organization when email is provided
CREATE UNIQUE INDEX uq_suppliers_org_email_ci
    ON suppliers (organization_id, LOWER(email))
    WHERE email IS NOT NULL;

CREATE UNIQUE INDEX uq_customers_org_email_ci
    ON customers (organization_id, LOWER(email))
    WHERE email IS NOT NULL;
