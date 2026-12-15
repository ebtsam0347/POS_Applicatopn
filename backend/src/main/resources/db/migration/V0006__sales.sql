-- Phase 5: the till. Shifts (cash drawer per cashier), bills with lines and
-- split payments, cash paid in/out of the drawer. Every bill posts its journal
-- entry and stock movements in the same transaction it is saved in.

CREATE SCHEMA IF NOT EXISTS sales;

-- One drawer session per cashier per branch. Only one OPEN shift per cashier.
CREATE TABLE sales.shifts (
    id                bigint GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    shift_no          varchar(40)   NOT NULL UNIQUE,
    branch_id         bigint        NOT NULL REFERENCES core.branches (id),
    user_id           bigint        NOT NULL REFERENCES auth.users (id),
    cashier_name      varchar(120)  NOT NULL,
    status            varchar(10)   NOT NULL DEFAULT 'OPEN',
    opened_at         timestamp     NOT NULL,
    opening_cash      numeric(15,2) NOT NULL,
    closed_at         timestamp,
    closed_by         varchar(60),
    expected_cash     numeric(15,2),
    counted_cash      numeric(15,2),
    difference        numeric(15,2),
    close_note        varchar(500),
    journal_entry_id  bigint REFERENCES accounting.journal_entries (id),
    created_at        timestamp     NOT NULL,
    updated_at        timestamp     NOT NULL,
    created_by        varchar(60)   NOT NULL,
    updated_by        varchar(60)   NOT NULL,
    ip_address        varchar(45),
    CONSTRAINT shifts_status CHECK (status IN ('OPEN', 'CLOSED')),
    CONSTRAINT shifts_opening_nonneg CHECK (opening_cash >= 0),
    CONSTRAINT shifts_closed_complete CHECK (status = 'OPEN' OR (closed_at IS NOT NULL AND counted_cash IS NOT NULL))
);
CREATE UNIQUE INDEX shifts_one_open_per_user ON sales.shifts (user_id, branch_id) WHERE status = 'OPEN';
CREATE INDEX shifts_branch_opened_idx ON sales.shifts (branch_id, opened_at DESC);

-- ---------------------------------------------------------------- bills
CREATE TABLE sales.invoices (
    id                   bigint GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    invoice_no           varchar(40)   NOT NULL UNIQUE,
    idempotency_key      varchar(64)   NOT NULL UNIQUE,
    branch_id            bigint        NOT NULL REFERENCES core.branches (id),
    shift_id             bigint        NOT NULL REFERENCES sales.shifts (id),
    invoice_date         date          NOT NULL,
    sold_at              timestamp     NOT NULL,
    cashier              varchar(60)   NOT NULL,
    customer_id          bigint REFERENCES party.customers (id),
    salesman_id          bigint REFERENCES party.salesmen (id),
    status               varchar(10)   NOT NULL DEFAULT 'POSTED',
    -- gross = Σ qty × price; discount = line + bill discounts; total = gross − discount + round_off
    gross                numeric(15,2) NOT NULL,
    discount             numeric(15,2) NOT NULL,
    round_off            numeric(15,2) NOT NULL,
    total                numeric(15,2) NOT NULL,
    tendered             numeric(15,2) NOT NULL,
    change_due           numeric(15,2) NOT NULL,
    cost_total           numeric(15,2) NOT NULL,
    commission           numeric(15,2) NOT NULL DEFAULT 0,
    discount_approved_by varchar(60),
    notes                varchar(500),
    journal_entry_id     bigint REFERENCES accounting.journal_entries (id),
    created_at           timestamp     NOT NULL,
    updated_at           timestamp     NOT NULL,
    created_by           varchar(60)   NOT NULL,
    updated_by           varchar(60)   NOT NULL,
    ip_address           varchar(45),
    CONSTRAINT invoices_status CHECK (status IN ('POSTED', 'VOIDED')),
    CONSTRAINT invoices_amounts CHECK (gross >= 0 AND discount >= 0 AND discount <= gross AND total >= 0
        AND tendered >= total AND change_due = tendered - total AND cost_total >= 0 AND commission >= 0)
);
CREATE INDEX invoices_branch_date_idx ON sales.invoices (branch_id, invoice_date DESC);
CREATE INDEX invoices_shift_idx ON sales.invoices (shift_id);
CREATE INDEX invoices_customer_idx ON sales.invoices (customer_id) WHERE customer_id IS NOT NULL;

CREATE TABLE sales.invoice_lines (
    id           bigint GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    invoice_id   bigint        NOT NULL REFERENCES sales.invoices (id),
    line_no      int           NOT NULL,
    variant_id   bigint        NOT NULL REFERENCES catalog.variants (id),
    qty          int           NOT NULL,
    unit_price   numeric(15,2) NOT NULL,
    -- line discount plus this line's share of the bill discount
    discount     numeric(15,2) NOT NULL,
    line_total   numeric(15,2) NOT NULL,
    unit_cost    numeric(15,4) NOT NULL,
    cost_total   numeric(15,2) NOT NULL,
    CONSTRAINT invoice_lines_qty CHECK (qty > 0),
    CONSTRAINT invoice_lines_amounts CHECK (unit_price >= 0 AND discount >= 0
        AND line_total = qty * unit_price - discount AND line_total >= 0),
    CONSTRAINT invoice_lines_no_uq UNIQUE (invoice_id, line_no)
);
CREATE INDEX invoice_lines_variant_idx ON sales.invoice_lines (variant_id);

-- Money received for a bill. For cash, amount is what stays in the drawer
-- (tendered minus change); the change itself is kept on the bill.
CREATE TABLE sales.invoice_payments (
    id                 bigint GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    invoice_id         bigint        NOT NULL REFERENCES sales.invoices (id),
    line_no            int           NOT NULL,
    payment_method_id  bigint        NOT NULL REFERENCES accounting.payment_methods (id),
    method_code        varchar(20)   NOT NULL,
    kind               varchar(15)   NOT NULL,
    account_id         bigint        NOT NULL REFERENCES accounting.accounts (id),
    amount             numeric(15,2) NOT NULL,
    reference          varchar(60),
    CONSTRAINT invoice_payments_positive CHECK (amount > 0),
    CONSTRAINT invoice_payments_no_uq UNIQUE (invoice_id, line_no)
);

-- ---------------------------------------------------------------- drawer cash in/out
CREATE TABLE sales.cash_movements (
    id                bigint GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    movement_no       varchar(40)   NOT NULL UNIQUE,
    shift_id          bigint        NOT NULL REFERENCES sales.shifts (id),
    branch_id         bigint        NOT NULL REFERENCES core.branches (id),
    direction         varchar(3)    NOT NULL,
    amount            numeric(15,2) NOT NULL,
    account_id        bigint        NOT NULL REFERENCES accounting.accounts (id),
    reason            varchar(200)  NOT NULL,
    journal_entry_id  bigint REFERENCES accounting.journal_entries (id),
    created_at        timestamp     NOT NULL,
    updated_at        timestamp     NOT NULL,
    created_by        varchar(60)   NOT NULL,
    updated_by        varchar(60)   NOT NULL,
    ip_address        varchar(45),
    CONSTRAINT cash_movements_direction CHECK (direction IN ('IN', 'OUT')),
    CONSTRAINT cash_movements_positive CHECK (amount > 0)
);
CREATE INDEX cash_movements_shift_idx ON sales.cash_movements (shift_id);

INSERT INTO core.settings (key, value, created_at, updated_at, created_by, updated_by) VALUES
 ('sales.round-to', '1', now(), now(), 'system', 'system');
