-- Phase 5b: returns and exchanges (refund in cash, as a store credit note or off
-- the customer's account), voiding a bill, store credit notes, and payments
-- received from customers who bought on account.

-- ---------------------------------------------------------------- voids
ALTER TABLE sales.invoices
    ADD COLUMN voided_at          timestamp,
    ADD COLUMN voided_by          varchar(60),
    ADD COLUMN void_approved_by   varchar(60),
    ADD COLUMN void_reason        varchar(300),
    ADD COLUMN void_entry_id      bigint REFERENCES accounting.journal_entries (id),
    ADD CONSTRAINT invoices_void_complete CHECK (status = 'POSTED' OR (voided_at IS NOT NULL AND void_reason IS NOT NULL));

-- ---------------------------------------------------------------- store credit notes
CREATE TABLE sales.credit_notes (
    id           bigint GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    note_no      varchar(40)   NOT NULL UNIQUE,
    branch_id    bigint        NOT NULL REFERENCES core.branches (id),
    customer_id  bigint REFERENCES party.customers (id),
    amount       numeric(15,2) NOT NULL,
    balance      numeric(15,2) NOT NULL,
    issued_at    timestamp     NOT NULL,
    created_at   timestamp     NOT NULL,
    updated_at   timestamp     NOT NULL,
    created_by   varchar(60)   NOT NULL,
    updated_by   varchar(60)   NOT NULL,
    ip_address   varchar(45),
    CONSTRAINT credit_notes_amounts CHECK (amount > 0 AND balance >= 0 AND balance <= amount)
);

-- ---------------------------------------------------------------- returns
CREATE TABLE sales.returns (
    id                bigint GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    return_no         varchar(40)   NOT NULL UNIQUE,
    idempotency_key   varchar(64)   NOT NULL UNIQUE,
    branch_id         bigint        NOT NULL REFERENCES core.branches (id),
    shift_id          bigint REFERENCES sales.shifts (id),
    invoice_id        bigint        NOT NULL REFERENCES sales.invoices (id),
    customer_id       bigint REFERENCES party.customers (id),
    return_date       date          NOT NULL,
    returned_at       timestamp     NOT NULL,
    cashier           varchar(60)   NOT NULL,
    -- gross = Σ qty × price; discount = the original discount on those pieces; total = gross − discount + round_off
    gross             numeric(15,2) NOT NULL,
    discount          numeric(15,2) NOT NULL,
    round_off         numeric(15,2) NOT NULL,
    total             numeric(15,2) NOT NULL,
    cost_total        numeric(15,2) NOT NULL,
    refund_method     varchar(15)   NOT NULL,
    credit_note_id    bigint REFERENCES sales.credit_notes (id),
    reason            varchar(300)  NOT NULL,
    approved_by       varchar(60),
    journal_entry_id  bigint REFERENCES accounting.journal_entries (id),
    created_at        timestamp     NOT NULL,
    updated_at        timestamp     NOT NULL,
    created_by        varchar(60)   NOT NULL,
    updated_by        varchar(60)   NOT NULL,
    ip_address        varchar(45),
    CONSTRAINT returns_refund_method CHECK (refund_method IN ('CASH', 'STORE_CREDIT', 'ACCOUNT')),
    CONSTRAINT returns_cash_needs_shift CHECK (refund_method <> 'CASH' OR shift_id IS NOT NULL),
    CONSTRAINT returns_note CHECK ((refund_method = 'STORE_CREDIT') = (credit_note_id IS NOT NULL)),
    CONSTRAINT returns_amounts CHECK (gross > 0 AND discount >= 0 AND discount <= gross AND total >= 0 AND cost_total >= 0)
);
CREATE INDEX returns_invoice_idx ON sales.returns (invoice_id);
CREATE INDEX returns_shift_idx ON sales.returns (shift_id);

CREATE TABLE sales.return_lines (
    id               bigint GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    return_id        bigint        NOT NULL REFERENCES sales.returns (id),
    line_no          int           NOT NULL,
    invoice_line_id  bigint        NOT NULL REFERENCES sales.invoice_lines (id),
    variant_id       bigint        NOT NULL REFERENCES catalog.variants (id),
    qty              int           NOT NULL,
    unit_price       numeric(15,2) NOT NULL,
    discount         numeric(15,2) NOT NULL,
    line_total       numeric(15,2) NOT NULL,
    unit_cost        numeric(15,4) NOT NULL,
    cost_total       numeric(15,2) NOT NULL,
    CONSTRAINT return_lines_qty CHECK (qty > 0),
    CONSTRAINT return_lines_amounts CHECK (discount >= 0 AND line_total = qty * unit_price - discount AND line_total >= 0),
    CONSTRAINT return_lines_no_uq UNIQUE (return_id, line_no)
);
CREATE INDEX return_lines_invoice_line_idx ON sales.return_lines (invoice_line_id);

-- Credit notes spent at the till (payments of kind STORE_CREDIT name the note).
ALTER TABLE sales.invoice_payments ADD COLUMN credit_note_id bigint REFERENCES sales.credit_notes (id);

-- ---------------------------------------------------------------- customer payments
CREATE TABLE sales.customer_receipts (
    id                 bigint GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    receipt_no         varchar(40)   NOT NULL UNIQUE,
    branch_id          bigint        NOT NULL REFERENCES core.branches (id),
    shift_id           bigint REFERENCES sales.shifts (id),
    customer_id        bigint        NOT NULL REFERENCES party.customers (id),
    payment_method_id  bigint        NOT NULL REFERENCES accounting.payment_methods (id),
    kind               varchar(15)   NOT NULL,
    account_id         bigint        NOT NULL REFERENCES accounting.accounts (id),
    amount             numeric(15,2) NOT NULL,
    reference          varchar(60),
    notes              varchar(300),
    received_at        timestamp     NOT NULL,
    journal_entry_id   bigint REFERENCES accounting.journal_entries (id),
    created_at         timestamp     NOT NULL,
    updated_at         timestamp     NOT NULL,
    created_by         varchar(60)   NOT NULL,
    updated_by         varchar(60)   NOT NULL,
    ip_address         varchar(45),
    CONSTRAINT customer_receipts_positive CHECK (amount > 0),
    CONSTRAINT customer_receipts_kind CHECK (kind IN ('CASH', 'CARD', 'WALLET', 'BANK')),
    CONSTRAINT customer_receipts_cash_shift CHECK (kind <> 'CASH' OR shift_id IS NOT NULL)
);
CREATE INDEX customer_receipts_customer_idx ON sales.customer_receipts (customer_id);
CREATE INDEX customer_receipts_shift_idx ON sales.customer_receipts (shift_id);

INSERT INTO auth.permissions (code, module, description) VALUES
 ('sales.receipts.write', 'sales', 'Take payments from customers who owe on account');

INSERT INTO auth.role_permissions (role_id, permission_code)
SELECT r.id, 'sales.receipts.write' FROM auth.roles r WHERE r.code IN ('MANAGER', 'CASHIER', 'ACCOUNTANT');

INSERT INTO core.settings (key, value, created_at, updated_at, created_by, updated_by) VALUES
 ('sales.return-days', '7', now(), now(), 'system', 'system');
