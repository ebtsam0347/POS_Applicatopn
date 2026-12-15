-- Phase 2: products with size/colour variants, barcodes, price history,
-- customers, suppliers and salesmen.

CREATE SCHEMA IF NOT EXISTS catalog;
CREATE SCHEMA IF NOT EXISTS party;

-- ---------------------------------------------------------------- catalog
CREATE TABLE catalog.categories (
    id          bigint GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    name        varchar(80)  NOT NULL,
    active      boolean      NOT NULL DEFAULT true,
    created_at  timestamp    NOT NULL,
    updated_at  timestamp    NOT NULL,
    created_by  varchar(60)  NOT NULL,
    updated_by  varchar(60)  NOT NULL,
    ip_address  varchar(45)
);
CREATE UNIQUE INDEX categories_name_uq ON catalog.categories (lower(name));

CREATE TABLE catalog.products (
    id                  bigint GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    article_code        varchar(30)  NOT NULL,
    name                varchar(150) NOT NULL,
    category_id         bigint REFERENCES catalog.categories (id),
    season              varchar(40),
    description         varchar(1000),
    active              boolean      NOT NULL DEFAULT true,
    shopify_product_id  varchar(60),
    created_at          timestamp    NOT NULL,
    updated_at          timestamp    NOT NULL,
    created_by          varchar(60)  NOT NULL,
    updated_by          varchar(60)  NOT NULL,
    ip_address          varchar(45)
);
CREATE UNIQUE INDEX products_article_uq ON catalog.products (upper(article_code));
CREATE UNIQUE INDEX products_shopify_uq ON catalog.products (shopify_product_id) WHERE shopify_product_id IS NOT NULL;
CREATE INDEX products_category_idx ON catalog.products (category_id);
CREATE INDEX products_name_idx ON catalog.products (lower(name));

CREATE TABLE catalog.variants (
    id                  bigint GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    product_id          bigint        NOT NULL REFERENCES catalog.products (id),
    sku                 varchar(60)   NOT NULL,
    barcode             varchar(40)   NOT NULL,
    size                varchar(20)   NOT NULL DEFAULT '',
    colour              varchar(40)   NOT NULL DEFAULT '',
    price               numeric(15,2) NOT NULL,
    reorder_level       int           NOT NULL DEFAULT 0,
    active              boolean       NOT NULL DEFAULT true,
    shopify_variant_id  varchar(60),
    version             bigint        NOT NULL DEFAULT 0,
    created_at          timestamp     NOT NULL,
    updated_at          timestamp     NOT NULL,
    created_by          varchar(60)   NOT NULL,
    updated_by          varchar(60)   NOT NULL,
    ip_address          varchar(45),
    CONSTRAINT variants_price_positive CHECK (price >= 0),
    CONSTRAINT variants_reorder_nonneg CHECK (reorder_level >= 0)
);
CREATE UNIQUE INDEX variants_sku_uq ON catalog.variants (upper(sku));
CREATE UNIQUE INDEX variants_barcode_uq ON catalog.variants (barcode);
CREATE UNIQUE INDEX variants_option_uq ON catalog.variants (product_id, lower(size), lower(colour));
CREATE UNIQUE INDEX variants_shopify_uq ON catalog.variants (shopify_variant_id) WHERE shopify_variant_id IS NOT NULL;

-- Barcodes we make ourselves: EAN-13 starting 20 (in-store range), 10-digit
-- running number, check digit.
CREATE SEQUENCE catalog.barcode_seq START 1;

CREATE TABLE catalog.price_history (
    id          bigint GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    variant_id  bigint        NOT NULL REFERENCES catalog.variants (id),
    old_price   numeric(15,2) NOT NULL,
    new_price   numeric(15,2) NOT NULL,
    reason      varchar(200),
    changed_at  timestamp     NOT NULL,
    changed_by  varchar(60)   NOT NULL
);
CREATE INDEX price_history_variant_idx ON catalog.price_history (variant_id, changed_at DESC);

-- ---------------------------------------------------------------- party
CREATE TABLE party.customers (
    id            bigint GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    name          varchar(120)  NOT NULL,
    phone         varchar(20),
    email         varchar(120),
    address       varchar(255),
    credit_limit  numeric(15,2) NOT NULL DEFAULT 0,
    notes         varchar(500),
    active        boolean       NOT NULL DEFAULT true,
    created_at    timestamp     NOT NULL,
    updated_at    timestamp     NOT NULL,
    created_by    varchar(60)   NOT NULL,
    updated_by    varchar(60)   NOT NULL,
    ip_address    varchar(45),
    CONSTRAINT customers_credit_nonneg CHECK (credit_limit >= 0)
);
CREATE UNIQUE INDEX customers_phone_uq ON party.customers (phone) WHERE phone IS NOT NULL;
CREATE INDEX customers_name_idx ON party.customers (lower(name));

CREATE TABLE party.suppliers (
    id                  bigint GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    name                varchar(120) NOT NULL,
    contact_person      varchar(120),
    phone               varchar(20),
    email               varchar(120),
    address             varchar(255),
    ntn                 varchar(20),
    payment_terms_days  int          NOT NULL DEFAULT 0,
    notes               varchar(500),
    active              boolean      NOT NULL DEFAULT true,
    created_at          timestamp    NOT NULL,
    updated_at          timestamp    NOT NULL,
    created_by          varchar(60)  NOT NULL,
    updated_by          varchar(60)  NOT NULL,
    ip_address          varchar(45),
    CONSTRAINT suppliers_terms_nonneg CHECK (payment_terms_days >= 0)
);
CREATE UNIQUE INDEX suppliers_name_uq ON party.suppliers (lower(name));

CREATE TABLE party.salesmen (
    id                  bigint GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    name                varchar(120) NOT NULL,
    phone               varchar(20),
    branch_id           bigint       NOT NULL REFERENCES core.branches (id),
    commission_percent  numeric(5,2) NOT NULL DEFAULT 0,
    active              boolean      NOT NULL DEFAULT true,
    created_at          timestamp    NOT NULL,
    updated_at          timestamp    NOT NULL,
    created_by          varchar(60)  NOT NULL,
    updated_by          varchar(60)  NOT NULL,
    ip_address          varchar(45),
    CONSTRAINT salesmen_commission_range CHECK (commission_percent BETWEEN 0 AND 100)
);
CREATE INDEX salesmen_branch_idx ON party.salesmen (branch_id);

-- ---------------------------------------------------------------- permissions
INSERT INTO auth.permissions (code, module, description) VALUES
 ('party.salesmen.read',  'party',   'See salesmen'),
 ('party.salesmen.write', 'party',   'Create and edit salesmen and their commission'),
 ('catalog.import.run',   'catalog', 'Import products from Excel or Shopify');

INSERT INTO auth.role_permissions (role_id, permission_code)
SELECT r.id, p.code FROM auth.roles r JOIN auth.permissions p
  ON p.code IN ('party.salesmen.read', 'party.salesmen.write', 'catalog.import.run')
WHERE r.code = 'MANAGER';

INSERT INTO auth.role_permissions (role_id, permission_code)
SELECT r.id, p.code FROM auth.roles r JOIN auth.permissions p ON p.code IN ('party.salesmen.read')
WHERE r.code IN ('CASHIER', 'ACCOUNTANT');

INSERT INTO auth.role_permissions (role_id, permission_code)
SELECT r.id, p.code FROM auth.roles r JOIN auth.permissions p ON p.code IN ('catalog.import.run')
WHERE r.code = 'STOCK_KEEPER';

INSERT INTO catalog.categories (name, created_at, updated_at, created_by, updated_by) VALUES
 ('Jackets', now(), now(), 'system', 'system'),
 ('Sweaters', now(), now(), 'system', 'system'),
 ('Trousers', now(), now(), 'system', 'system'),
 ('Jeans', now(), now(), 'system', 'system'),
 ('Tracksuits', now(), now(), 'system', 'system'),
 ('Shirts', now(), now(), 'system', 'system'),
 ('T-Shirts', now(), now(), 'system', 'system');
