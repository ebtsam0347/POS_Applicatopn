-- Phase 4: stock per branch with weighted average cost, every movement logged,
-- purchases (GRN), purchase returns, adjustments, stock counts, supplier payments.

CREATE SCHEMA IF NOT EXISTS inventory;

-- One row per branch × item. Locked (SELECT … FOR UPDATE) whenever quantity
-- changes, in item-id order, so two tills can't sell the same last piece.
CREATE TABLE inventory.stock_levels (
    branch_id   bigint        NOT NULL REFERENCES core.branches (id),
    variant_id  bigint        NOT NULL REFERENCES catalog.variants (id),
    qty         int           NOT NULL DEFAULT 0,
    avg_cost    numeric(15,4) NOT NULL DEFAULT 0,
    updated_at  timestamp     NOT NULL,
    PRIMARY KEY (branch_id, variant_id),
    CONSTRAINT stock_levels_cost_nonneg CHECK (avg_cost >= 0)
);

CREATE TABLE inventory.stock_movements (
    id            bigint GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    branch_id     bigint        NOT NULL,
    variant_id    bigint        NOT NULL,
    qty_change    int           NOT NULL,
    unit_cost     numeric(15,4) NOT NULL,
    value         numeric(15,2) NOT NULL,
    qty_after     int           NOT NULL,
    movement_type varchar(20)   NOT NULL,
    doc_type      varchar(20)   NOT NULL,
    doc_id        bigint        NOT NULL,
    doc_no        varchar(40)   NOT NULL,
    occurred_at   timestamp     NOT NULL,
    created_by    varchar(60)   NOT NULL,
    CONSTRAINT stock_movements_nonzero CHECK (qty_change <> 0),
    CONSTRAINT stock_movements_type CHECK (movement_type IN ('OPENING', 'PURCHASE', 'PURCHASE_RETURN', 'SALE',
        'SALE_RETURN', 'ADJUSTMENT', 'COUNT', 'TRANSFER_OUT', 'TRANSFER_IN'))
);
CREATE INDEX stock_movements_variant_idx ON inventory.stock_movements (variant_id, branch_id, occurred_at DESC);
CREATE INDEX stock_movements_doc_idx ON inventory.stock_movements (doc_type, doc_id);

-- ---------------------------------------------------------------- purchases (GRN)
CREATE TABLE inventory.purchases (
    id                   bigint GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    purchase_no          varchar(40)   NOT NULL UNIQUE,
    branch_id            bigint        NOT NULL REFERENCES core.branches (id),
    supplier_id          bigint        NOT NULL REFERENCES party.suppliers (id),
    supplier_invoice_no  varchar(60),
    purchase_date        date          NOT NULL,
    due_date             date          NOT NULL,
    total                numeric(15,2) NOT NULL,
    notes                varchar(500),
    journal_entry_id     bigint REFERENCES accounting.journal_entries (id),
    created_at           timestamp     NOT NULL,
    updated_at           timestamp     NOT NULL,
    created_by           varchar(60)   NOT NULL,
    updated_by           varchar(60)   NOT NULL,
    ip_address           varchar(45),
    CONSTRAINT purchases_total_positive CHECK (total > 0)
);
CREATE UNIQUE INDEX purchases_supplier_invoice_uq ON inventory.purchases (supplier_id, lower(supplier_invoice_no))
    WHERE supplier_invoice_no IS NOT NULL;
CREATE INDEX purchases_date_idx ON inventory.purchases (purchase_date DESC);

CREATE TABLE inventory.purchase_lines (
    id           bigint GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    purchase_id  bigint        NOT NULL REFERENCES inventory.purchases (id),
    line_no      int           NOT NULL,
    variant_id   bigint        NOT NULL REFERENCES catalog.variants (id),
    qty          int           NOT NULL,
    unit_cost    numeric(15,2) NOT NULL,
    line_total   numeric(15,2) NOT NULL,
    CONSTRAINT purchase_lines_qty CHECK (qty > 0),
    CONSTRAINT purchase_lines_cost CHECK (unit_cost >= 0)
);

-- ---------------------------------------------------------------- purchase returns
CREATE TABLE inventory.purchase_returns (
    id                bigint GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    return_no         varchar(40)   NOT NULL UNIQUE,
    branch_id         bigint        NOT NULL REFERENCES core.branches (id),
    supplier_id       bigint        NOT NULL REFERENCES party.suppliers (id),
    purchase_id       bigint REFERENCES inventory.purchases (id),
    return_date       date          NOT NULL,
    total             numeric(15,2) NOT NULL,
    reason            varchar(500)  NOT NULL,
    journal_entry_id  bigint REFERENCES accounting.journal_entries (id),
    created_at        timestamp     NOT NULL,
    updated_at        timestamp     NOT NULL,
    created_by        varchar(60)   NOT NULL,
    updated_by        varchar(60)   NOT NULL,
    ip_address        varchar(45)
);

CREATE TABLE inventory.purchase_return_lines (
    id          bigint GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    return_id   bigint        NOT NULL REFERENCES inventory.purchase_returns (id),
    line_no     int           NOT NULL,
    variant_id  bigint        NOT NULL REFERENCES catalog.variants (id),
    qty         int           NOT NULL,
    unit_cost   numeric(15,2) NOT NULL,
    line_total  numeric(15,2) NOT NULL,
    CONSTRAINT purchase_return_lines_qty CHECK (qty > 0)
);

-- ---------------------------------------------------------------- adjustments
-- OPENING: first stock (Dr Inventory, Cr Opening balance equity).
-- DAMAGE / CORRECTION / COUNT: shortage or excess (Stock shortage / Stock excess).
CREATE TABLE inventory.adjustments (
    id                bigint GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    adjustment_no     varchar(40)   NOT NULL UNIQUE,
    branch_id         bigint        NOT NULL REFERENCES core.branches (id),
    adjustment_date   date          NOT NULL,
    kind              varchar(15)   NOT NULL,
    reason            varchar(500)  NOT NULL,
    total_value       numeric(15,2) NOT NULL,
    journal_entry_id  bigint REFERENCES accounting.journal_entries (id),
    created_at        timestamp     NOT NULL,
    updated_at        timestamp     NOT NULL,
    created_by        varchar(60)   NOT NULL,
    updated_by        varchar(60)   NOT NULL,
    ip_address        varchar(45),
    CONSTRAINT adjustments_kind CHECK (kind IN ('OPENING', 'DAMAGE', 'CORRECTION', 'COUNT'))
);

CREATE TABLE inventory.adjustment_lines (
    id             bigint GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    adjustment_id  bigint        NOT NULL REFERENCES inventory.adjustments (id),
    line_no        int           NOT NULL,
    variant_id     bigint        NOT NULL REFERENCES catalog.variants (id),
    qty_change     int           NOT NULL,
    unit_cost      numeric(15,4) NOT NULL,
    value          numeric(15,2) NOT NULL,
    CONSTRAINT adjustment_lines_nonzero CHECK (qty_change <> 0)
);

-- ---------------------------------------------------------------- stock counts
CREATE TABLE inventory.stock_counts (
    id             bigint GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    count_no       varchar(40)  NOT NULL UNIQUE,
    branch_id      bigint       NOT NULL REFERENCES core.branches (id),
    status         varchar(10)  NOT NULL DEFAULT 'OPEN',
    notes          varchar(500),
    category_id    bigint REFERENCES catalog.categories (id),
    adjustment_id  bigint REFERENCES inventory.adjustments (id),
    approved_at    timestamp,
    approved_by    varchar(60),
    created_at     timestamp    NOT NULL,
    updated_at     timestamp    NOT NULL,
    created_by     varchar(60)  NOT NULL,
    updated_by     varchar(60)  NOT NULL,
    ip_address     varchar(45),
    CONSTRAINT stock_counts_status CHECK (status IN ('OPEN', 'APPROVED', 'CANCELLED'))
);
-- one open count per branch at a time
CREATE UNIQUE INDEX stock_counts_one_open ON inventory.stock_counts (branch_id) WHERE status = 'OPEN';

CREATE TABLE inventory.stock_count_lines (
    count_id     bigint NOT NULL REFERENCES inventory.stock_counts (id),
    variant_id   bigint NOT NULL REFERENCES catalog.variants (id),
    counted_qty  int    NOT NULL DEFAULT 0,
    PRIMARY KEY (count_id, variant_id),
    CONSTRAINT stock_count_lines_nonneg CHECK (counted_qty >= 0)
);

-- ---------------------------------------------------------------- supplier payments
CREATE TABLE inventory.supplier_payments (
    id                bigint GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    payment_no        varchar(40)   NOT NULL UNIQUE,
    branch_id         bigint        NOT NULL REFERENCES core.branches (id),
    supplier_id       bigint        NOT NULL REFERENCES party.suppliers (id),
    payment_date      date          NOT NULL,
    amount            numeric(15,2) NOT NULL,
    paid_from_account bigint        NOT NULL REFERENCES accounting.accounts (id),
    reference         varchar(80),
    notes             varchar(500),
    journal_entry_id  bigint REFERENCES accounting.journal_entries (id),
    created_at        timestamp     NOT NULL,
    updated_at        timestamp     NOT NULL,
    created_by        varchar(60)   NOT NULL,
    updated_by        varchar(60)   NOT NULL,
    ip_address        varchar(45),
    CONSTRAINT supplier_payments_positive CHECK (amount > 0)
);
CREATE INDEX supplier_payments_supplier_idx ON inventory.supplier_payments (supplier_id, payment_date DESC);
