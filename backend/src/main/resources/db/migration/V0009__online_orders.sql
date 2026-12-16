-- Phase 8a: Shopify stock push and online orders.
CREATE SCHEMA IF NOT EXISTS online;

-- Shopify's inventory item behind each variant (needed to set its stock).
ALTER TABLE catalog.variants ADD COLUMN shopify_inventory_item_id varchar(60);

-- An order from the Shopify store. OPEN reserves stock; FULFILLED is a sale
-- (stock out, revenue posted); CANCELLED released the reservation; RETURNED took a
-- fulfilled order back (refused at the door or refunded).
CREATE TABLE online.orders (
    id                  bigint GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    shopify_order_id    varchar(60)   NOT NULL UNIQUE,
    order_name          varchar(30)   NOT NULL,
    branch_id           bigint        NOT NULL REFERENCES core.branches (id),
    status              varchar(12)   NOT NULL,
    payment_kind        varchar(10)   NOT NULL,
    gateway             varchar(120),
    financial_status    varchar(30),
    fulfillment_status  varchar(30),
    customer_name       varchar(120),
    phone               varchar(40),
    city                varchar(80),
    address             varchar(300),
    subtotal            numeric(15,2) NOT NULL,
    discount            numeric(15,2) NOT NULL DEFAULT 0,
    shipping            numeric(15,2) NOT NULL DEFAULT 0,
    total               numeric(15,2) NOT NULL,
    cost_total          numeric(15,2) NOT NULL DEFAULT 0,
    placed_at           timestamp     NOT NULL,
    shopify_updated_at  timestamp     NOT NULL,
    fulfilled_at        timestamp,
    cancelled_at        timestamp,
    returned_at         timestamp,
    sale_no             varchar(40),
    sale_journal_id     bigint REFERENCES accounting.journal_entries (id),
    return_journal_id   bigint REFERENCES accounting.journal_entries (id),
    attention           varchar(300),
    created_at          timestamp     NOT NULL,
    updated_at          timestamp     NOT NULL,
    CONSTRAINT online_orders_status CHECK (status IN ('OPEN', 'FULFILLED', 'CANCELLED', 'RETURNED')),
    CONSTRAINT online_orders_payment CHECK (payment_kind IN ('COD', 'PREPAID'))
);
CREATE INDEX online_orders_status_idx ON online.orders (status, placed_at DESC);
CREATE INDEX online_orders_placed_idx ON online.orders (placed_at DESC);

CREATE TABLE online.order_lines (
    id               bigint GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    order_id         bigint        NOT NULL REFERENCES online.orders (id) ON DELETE CASCADE,
    shopify_line_id  varchar(60)   NOT NULL,
    variant_id       bigint REFERENCES catalog.variants (id),
    sku              varchar(60),
    title            varchar(255)  NOT NULL,
    qty              int           NOT NULL,
    unit_price       numeric(15,2) NOT NULL,
    discount         numeric(15,2) NOT NULL DEFAULT 0,
    unit_cost        numeric(15,4),
    cost_total       numeric(15,2),
    CONSTRAINT order_lines_qty CHECK (qty >= 0)
);
CREATE INDEX online_order_lines_order_idx ON online.order_lines (order_id);
CREATE INDEX online_order_lines_variant_idx ON online.order_lines (variant_id);

-- The stock figure last sent to Shopify for each variant, so only changes are pushed.
CREATE TABLE online.pushed_stock (
    variant_id  bigint    PRIMARY KEY REFERENCES catalog.variants (id),
    qty         int       NOT NULL,
    pushed_at   timestamp NOT NULL
);

-- Where the order pull got to, and when each job last ran.
CREATE TABLE online.sync_state (
    key         varchar(60)  PRIMARY KEY,
    value       varchar(500),
    updated_at  timestamp    NOT NULL
);

CREATE TABLE online.sync_runs (
    id          bigint GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    kind        varchar(10)  NOT NULL,
    started_at  timestamp    NOT NULL,
    finished_at timestamp    NOT NULL,
    ok          boolean      NOT NULL,
    changed     int          NOT NULL DEFAULT 0,
    message     varchar(1000),
    CONSTRAINT sync_runs_kind CHECK (kind IN ('STOCK', 'ORDERS'))
);
CREATE INDEX sync_runs_started_idx ON online.sync_runs (started_at DESC);

INSERT INTO core.settings (key, value, created_at, updated_at, created_by, updated_by) VALUES
 ('online.sync-enabled', 'false', now(), now(), 'system', 'system'),
 ('online.location-id',  '',      now(), now(), 'system', 'system'),
 ('online.branch-id',    (SELECT min(id)::text FROM core.branches), now(), now(), 'system', 'system');
