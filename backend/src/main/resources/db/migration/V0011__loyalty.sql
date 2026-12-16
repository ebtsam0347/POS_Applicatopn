-- Phase 10a: loyalty points. Every change to a customer's points is one row; the
-- balance is their sum. Points are not money in the books: a redemption is a bill
-- discount (Discounts allowed), so nothing is posted when points are earned.
CREATE TABLE party.loyalty_entries (
    id           bigint GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    customer_id  bigint       NOT NULL REFERENCES party.customers (id),
    points       int          NOT NULL,
    kind         varchar(10)  NOT NULL,
    invoice_id   bigint REFERENCES sales.invoices (id),
    return_id    bigint REFERENCES sales.returns (id),
    note         varchar(200),
    created_at   timestamp    NOT NULL,
    created_by   varchar(60)  NOT NULL,
    CONSTRAINT loyalty_kind CHECK (kind IN ('EARN', 'REDEEM', 'RETURN', 'VOID', 'ADJUST')),
    CONSTRAINT loyalty_nonzero CHECK (points <> 0)
);
CREATE INDEX loyalty_customer_idx ON party.loyalty_entries (customer_id, id DESC);
CREATE INDEX loyalty_invoice_idx ON party.loyalty_entries (invoice_id);

INSERT INTO core.settings (key, value, created_at, updated_at, created_by, updated_by) VALUES
 ('loyalty.enabled',        'false', now(), now(), 'system', 'system'),
 ('loyalty.points-per-100', '1',     now(), now(), 'system', 'system'),
 ('loyalty.point-value',    '1',     now(), now(), 'system', 'system'),
 ('loyalty.min-redeem',     '100',   now(), now(), 'system', 'system');
