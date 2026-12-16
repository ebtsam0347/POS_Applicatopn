-- Phase 8b: money from couriers (cash on delivery) and payment gateways.

-- One remittance: the delivered orders it pays for, what the courier or gateway kept
-- as charges, and the account the rest came into.
CREATE TABLE online.settlements (
    id                bigint GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    settlement_no     varchar(40)   NOT NULL UNIQUE,
    kind              varchar(10)   NOT NULL,
    branch_id         bigint        NOT NULL REFERENCES core.branches (id),
    payer             varchar(80)   NOT NULL,
    settled_on        date          NOT NULL,
    account_id        bigint        NOT NULL REFERENCES accounting.accounts (id),
    orders_total      numeric(15,2) NOT NULL,
    charges           numeric(15,2) NOT NULL DEFAULT 0,
    received          numeric(15,2) NOT NULL,
    reference         varchar(80),
    journal_entry_id  bigint REFERENCES accounting.journal_entries (id),
    created_at        timestamp     NOT NULL,
    created_by        varchar(60)   NOT NULL,
    CONSTRAINT settlements_kind CHECK (kind IN ('COD', 'GATEWAY')),
    CONSTRAINT settlements_amounts CHECK (charges >= 0 AND received >= 0 AND orders_total = charges + received)
);
CREATE INDEX settlements_date_idx ON online.settlements (settled_on DESC, id DESC);

ALTER TABLE online.orders ADD COLUMN settlement_id bigint REFERENCES online.settlements (id);
CREATE INDEX online_orders_unsettled_idx ON online.orders (payment_kind, fulfilled_at) WHERE status = 'FULFILLED' AND settlement_id IS NULL;
