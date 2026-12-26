-- =====================================================================
-- BizPOS - Business Management & POS System
-- PostgreSQL schema (PostgreSQL 13+)
--
-- WARNING: This file DROPS and recreates all BizPOS tables.
-- Run it with:  psql -U postgres -d bizpos -f schema.sql
--
-- The schema starts EMPTY: no sample products, sales, categories or users
-- (except the one bootstrap Admin account below). Enter your own data in the app.
--
-- Bootstrap Admin login (change the password after first sign in):
--   Email:    admin@example.com
--   Password: Admin@12345
-- =====================================================================

BEGIN;

DROP TABLE IF EXISTS audit_logs CASCADE;
DROP TABLE IF EXISTS shifts CASCADE;
DROP TABLE IF EXISTS transactions CASCADE;
DROP TABLE IF EXISTS products CASCADE;
DROP TABLE IF EXISTS categories CASCADE;
DROP TABLE IF EXISTS app_settings CASCADE;
DROP TABLE IF EXISTS users CASCADE;
DROP FUNCTION IF EXISTS prevent_audit_log_change() CASCADE;
DROP FUNCTION IF EXISTS set_updated_at() CASCADE;

CREATE FUNCTION set_updated_at() RETURNS TRIGGER AS $$
BEGIN
  NEW.updated_at = NOW();
  RETURN NEW;
END;
$$ LANGUAGE plpgsql;

-- ---------------------------------------------------------------------
-- 1. USERS  (two roles only: Admin, Staff)
-- ---------------------------------------------------------------------
CREATE TABLE users (
  id              SERIAL PRIMARY KEY,
  full_name       VARCHAR(120) NOT NULL,
  email           VARCHAR(255) NOT NULL,
  password_hash   TEXT NOT NULL,
  role            VARCHAR(10) CHECK (role IN ('Admin', 'Staff')),
  job_title       VARCHAR(80),
  -- RBAC permissions for Staff accounts (comma separated). Admin always has all permissions.
  permissions     VARCHAR(500) NOT NULL DEFAULT 'sales.create,products.view,expenses.create,shift.view',
  status          VARCHAR(10) NOT NULL DEFAULT 'PENDING'
                  CHECK (status IN ('PENDING', 'ACTIVE', 'REJECTED')),
  approved_by     INTEGER REFERENCES users(id) ON DELETE SET NULL,
  approved_at     TIMESTAMPTZ,
  rejected_by     INTEGER REFERENCES users(id) ON DELETE SET NULL,
  rejected_at     TIMESTAMPTZ,
  rejection_reason VARCHAR(255),
  last_login_at   TIMESTAMPTZ,
  created_at      TIMESTAMPTZ NOT NULL DEFAULT NOW(),
  updated_at      TIMESTAMPTZ NOT NULL DEFAULT NOW(),
  CONSTRAINT users_email_unique UNIQUE (email),
  -- An ACTIVE account must have a role. PENDING and REJECTED accounts have no role.
  CONSTRAINT users_active_needs_role CHECK (status <> 'ACTIVE' OR role IS NOT NULL)
);

CREATE UNIQUE INDEX idx_users_email_lower ON users (LOWER(email));
CREATE INDEX idx_users_status ON users (status);

CREATE TRIGGER users_set_updated_at
  BEFORE UPDATE ON users
  FOR EACH ROW EXECUTE FUNCTION set_updated_at();

-- ---------------------------------------------------------------------
-- 2. PRODUCTS  (tracked stock products + non-stock / misc items / services)
-- ---------------------------------------------------------------------
CREATE TABLE products (
  id                 SERIAL PRIMARY KEY,
  sku_or_id          VARCHAR(64) NOT NULL,
  name               VARCHAR(160) NOT NULL,
  category           VARCHAR(80) NOT NULL DEFAULT 'General',
  is_misc            BOOLEAN NOT NULL DEFAULT FALSE,
  purchase_price     NUMERIC(14,2) NOT NULL DEFAULT 0 CHECK (purchase_price >= 0),
  selling_price      NUMERIC(14,2) NOT NULL CHECK (selling_price >= 0),
  current_stock      INTEGER NOT NULL DEFAULT 0,
  min_stock_threshold INTEGER NOT NULL DEFAULT 0 CHECK (min_stock_threshold >= 0),
  supplier           VARCHAR(160),
  is_active          BOOLEAN NOT NULL DEFAULT TRUE,
  created_by         INTEGER REFERENCES users(id) ON DELETE SET NULL,
  created_at         TIMESTAMPTZ NOT NULL DEFAULT NOW(),
  updated_at         TIMESTAMPTZ NOT NULL DEFAULT NOW()
);

-- SKU is unique regardless of letter case
CREATE UNIQUE INDEX idx_products_sku_lower ON products (LOWER(sku_or_id));
CREATE INDEX idx_products_category ON products (category);
CREATE INDEX idx_products_active ON products (is_active);

CREATE TRIGGER products_set_updated_at
  BEFORE UPDATE ON products
  FOR EACH ROW EXECUTE FUNCTION set_updated_at();

-- ---------------------------------------------------------------------
-- 3. TRANSACTIONS  (one unified ledger for all money in / money out)
--    type: SALE (in), PURCHASE (out), EXPENSE (out), REFUND (out)
--    Rows are never deleted. Admin voids a row (soft delete) with a reason.
-- ---------------------------------------------------------------------
CREATE TABLE transactions (
  id                 BIGSERIAL PRIMARY KEY,
  group_id           UUID,                       -- rows of one multi-item sale share a group_id
  created_at         TIMESTAMPTZ NOT NULL DEFAULT NOW(),
  type               VARCHAR(10) NOT NULL CHECK (type IN ('SALE', 'PURCHASE', 'EXPENSE', 'REFUND')),
  category           VARCHAR(80) NOT NULL DEFAULT 'General',
  item_or_service_name VARCHAR(160) NOT NULL,
  quantity           INTEGER NOT NULL CHECK (quantity > 0),
  unit_price         NUMERIC(14,2) NOT NULL CHECK (unit_price >= 0),
  unit_cost_snapshot NUMERIC(14,2) NOT NULL DEFAULT 0 CHECK (unit_cost_snapshot >= 0),
  total_amount       NUMERIC(14,2) NOT NULL CHECK (total_amount >= 0),
  payment_method     VARCHAR(20) NOT NULL CHECK (payment_method IN ('Cash', 'Mobile Money', 'Bank/Card')),
  reference_note     VARCHAR(500),
  created_by         INTEGER NOT NULL REFERENCES users(id),
  product_id         INTEGER REFERENCES products(id),
  refund_of_id       BIGINT REFERENCES transactions(id),
  is_voided          BOOLEAN NOT NULL DEFAULT FALSE,
  voided_by          INTEGER REFERENCES users(id),
  voided_at          TIMESTAMPTZ,
  void_reason        VARCHAR(500),
  CONSTRAINT transactions_void_requires_reason CHECK (
    is_voided = FALSE OR (
      voided_by IS NOT NULL AND voided_at IS NOT NULL
      AND void_reason IS NOT NULL AND length(trim(void_reason)) > 0
    )
  ),
  CONSTRAINT transactions_refund_needs_original CHECK (type <> 'REFUND' OR refund_of_id IS NOT NULL)
);

CREATE INDEX idx_transactions_created_at ON transactions (created_at);
CREATE INDEX idx_transactions_type ON transactions (type);
CREATE INDEX idx_transactions_created_by ON transactions (created_by);
CREATE INDEX idx_transactions_product ON transactions (product_id);
CREATE INDEX idx_transactions_refund_of ON transactions (refund_of_id);
CREATE INDEX idx_transactions_group ON transactions (group_id);

-- ---------------------------------------------------------------------
-- 3b. SHIFTS  (one per user per business day: opening cash in hand, expected cash,
--     optional counted cash at close, and the gap between counted and expected)
-- ---------------------------------------------------------------------
CREATE TABLE shifts (
  id            BIGSERIAL PRIMARY KEY,
  user_id       INTEGER NOT NULL REFERENCES users(id) ON DELETE CASCADE,
  business_date DATE NOT NULL,
  opening_cash  NUMERIC(14,2) NOT NULL DEFAULT 0 CHECK (opening_cash >= 0),
  opened_note   VARCHAR(255),
  opened_at     TIMESTAMPTZ NOT NULL DEFAULT NOW(),
  expected_cash NUMERIC(14,2),
  counted_cash  NUMERIC(14,2),
  difference    NUMERIC(14,2),
  closed_note   VARCHAR(255),
  closed_at     TIMESTAMPTZ,
  status        VARCHAR(10) NOT NULL DEFAULT 'OPEN' CHECK (status IN ('OPEN', 'CLOSED')),
  CONSTRAINT shifts_user_date_unique UNIQUE (user_id, business_date)
);

-- ---------------------------------------------------------------------
-- 4. AUDIT LOGS  (append-only / immutable)
--    The triggers below block every UPDATE, DELETE and TRUNCATE.
--    The API never exposes a way to change or remove a row.
-- ---------------------------------------------------------------------
CREATE TABLE audit_logs (
  id            BIGSERIAL PRIMARY KEY,
  user_id       INTEGER REFERENCES users(id) ON DELETE SET NULL,
  action        VARCHAR(60) NOT NULL,
  target_table  VARCHAR(40),
  target_id     VARCHAR(64),
  old_value     JSONB,
  new_value     JSONB,
  ip_address    VARCHAR(64),
  created_at    TIMESTAMPTZ NOT NULL DEFAULT NOW()
);

CREATE INDEX idx_audit_logs_created_at ON audit_logs (created_at);
CREATE INDEX idx_audit_logs_user ON audit_logs (user_id);
CREATE INDEX idx_audit_logs_action ON audit_logs (action);

CREATE FUNCTION prevent_audit_log_change() RETURNS TRIGGER AS $$
BEGIN
  RAISE EXCEPTION 'audit_logs is append-only: % is not allowed', TG_OP;
END;
$$ LANGUAGE plpgsql;

CREATE TRIGGER audit_logs_no_update_delete
  BEFORE UPDATE OR DELETE ON audit_logs
  FOR EACH ROW EXECUTE FUNCTION prevent_audit_log_change();

CREATE TRIGGER audit_logs_no_truncate
  BEFORE TRUNCATE ON audit_logs
  FOR EACH STATEMENT EXECUTE FUNCTION prevent_audit_log_change();

-- ---------------------------------------------------------------------
-- 5. PRODUCT CATEGORIES  (Admin managed)
-- ---------------------------------------------------------------------
CREATE TABLE categories (
  id          SERIAL PRIMARY KEY,
  name        VARCHAR(80) NOT NULL,
  description VARCHAR(255),
  is_active   BOOLEAN NOT NULL DEFAULT TRUE,
  created_by  INTEGER REFERENCES users(id) ON DELETE SET NULL,
  created_at  TIMESTAMPTZ NOT NULL DEFAULT NOW(),
  updated_at  TIMESTAMPTZ NOT NULL DEFAULT NOW()
);

CREATE UNIQUE INDEX idx_categories_name_lower ON categories (LOWER(name));

CREATE TRIGGER categories_set_updated_at
  BEFORE UPDATE ON categories
  FOR EACH ROW EXECUTE FUNCTION set_updated_at();

-- Only one default category. The Admin adds the real categories in Categories.
INSERT INTO categories (name) VALUES ('General');

-- ---------------------------------------------------------------------
-- 6. APP SETTINGS  (Admin managed key/value store)
-- ---------------------------------------------------------------------
CREATE TABLE app_settings (
  key        VARCHAR(60) PRIMARY KEY,
  value      TEXT NOT NULL DEFAULT '',
  updated_by INTEGER REFERENCES users(id) ON DELETE SET NULL,
  updated_at TIMESTAMPTZ NOT NULL DEFAULT NOW()
);

-- Empty defaults. The Admin enters the business details in Settings.
INSERT INTO app_settings (key, value) VALUES
  ('business_name', ''),
  ('business_address', ''),
  ('business_phone', ''),
  ('business_email', ''),
  ('currency_code', 'RWF'),
  ('currency_symbol', 'FRW'),
  ('currency_decimals', '0'),
  ('timezone', 'Africa/Kigali'),
  ('receipt_footer', ''),
  ('low_stock_default', '5'),
  ('shift_cash_control', 'true');

-- ---------------------------------------------------------------------
-- 7. BOOTSTRAP ADMIN - the only seeded account (change its password)
--    Email: admin@example.com   Password: Admin@12345  (bcrypt hash below)
-- ---------------------------------------------------------------------
INSERT INTO users (full_name, email, password_hash, role, job_title, permissions, status, approved_at)
VALUES (
  'System Administrator',
  'admin@example.com',
  '$2a$10$ridXt7hvBTOSUMCi.Nk/VOUpgFutuL/fIGOaw/5yLXcEjauLorRh6',
  'Admin',
  'Owner / Administrator',
  'sales.create,products.view,expenses.create,shift.view,products.manage,purchases.create,transactions.void,reports.view,users.manage,categories.manage,settings.manage,audit.view',
  'ACTIVE',
  NOW()
);

COMMIT;
