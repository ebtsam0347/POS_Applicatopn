-- Phase 3: double-entry accounting core.
-- Rules enforced here as well as in JournalService:
--   * every journal entry balances (sum of debits = sum of credits), checked at commit;
--   * each line is a debit or a credit, positive, never both;
--   * posted lines can't be changed or deleted; an entry can only be marked REVERSED.

CREATE SCHEMA IF NOT EXISTS accounting;

-- ---------------------------------------------------------------- numbering
-- Unbroken numbers per document type (and per branch where bills are per shop).
-- The row is locked while a number is taken, so two tills never get the same one.
CREATE TABLE core.document_sequences (
    id           bigint GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    doc_type     varchar(30) NOT NULL,
    branch_id    bigint REFERENCES core.branches (id),
    prefix       varchar(20) NOT NULL,
    next_number  bigint      NOT NULL DEFAULT 1,
    CONSTRAINT document_sequences_positive CHECK (next_number > 0)
);
CREATE UNIQUE INDEX document_sequences_uq ON core.document_sequences (doc_type, coalesce(branch_id, 0));

INSERT INTO core.document_sequences (doc_type, branch_id, prefix) VALUES ('JOURNAL', NULL, 'JE-');

-- ---------------------------------------------------------------- chart of accounts
CREATE TABLE accounting.accounts (
    id           bigint GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    code         varchar(10)  NOT NULL UNIQUE,
    name         varchar(100) NOT NULL,
    type         varchar(10)  NOT NULL,
    normal_side  varchar(6)   NOT NULL,
    parent_id    bigint REFERENCES accounting.accounts (id),
    is_postable  boolean      NOT NULL,
    system_key   varchar(40)  UNIQUE,
    active       boolean      NOT NULL DEFAULT true,
    created_at   timestamp    NOT NULL,
    updated_at   timestamp    NOT NULL,
    created_by   varchar(60)  NOT NULL,
    updated_by   varchar(60)  NOT NULL,
    ip_address   varchar(45),
    CONSTRAINT accounts_type_valid CHECK (type IN ('ASSET', 'LIABILITY', 'EQUITY', 'INCOME', 'EXPENSE')),
    CONSTRAINT accounts_side_valid CHECK (normal_side IN ('DEBIT', 'CREDIT')),
    CONSTRAINT accounts_code_format CHECK (code ~ '^[0-9]{4,10}$')
);
CREATE INDEX accounts_parent_idx ON accounting.accounts (parent_id);

-- ---------------------------------------------------------------- periods
CREATE TABLE accounting.fiscal_periods (
    id          bigint GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    year        int         NOT NULL,
    month       int         NOT NULL,
    start_date  date        NOT NULL,
    end_date    date        NOT NULL,
    status      varchar(10) NOT NULL DEFAULT 'OPEN',
    closed_at   timestamp,
    closed_by   varchar(60),
    CONSTRAINT fiscal_periods_status CHECK (status IN ('OPEN', 'CLOSED')),
    CONSTRAINT fiscal_periods_month CHECK (month BETWEEN 1 AND 12),
    CONSTRAINT fiscal_periods_uq UNIQUE (year, month)
);

-- ---------------------------------------------------------------- journal
CREATE TABLE accounting.journal_entries (
    id                bigint GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    entry_no          varchar(30)  NOT NULL UNIQUE,
    entry_date        date         NOT NULL,
    branch_id         bigint       NOT NULL REFERENCES core.branches (id),
    source_type       varchar(30)  NOT NULL,
    source_id         bigint,
    reference         varchar(80),
    narration         varchar(500) NOT NULL,
    status            varchar(10)  NOT NULL DEFAULT 'POSTED',
    reversal_of_id    bigint REFERENCES accounting.journal_entries (id),
    reversed_by_id    bigint REFERENCES accounting.journal_entries (id),
    total             numeric(15,2) NOT NULL,
    posted_at         timestamp    NOT NULL,
    posted_by         varchar(60)  NOT NULL,
    ip_address        varchar(45),
    CONSTRAINT journal_entries_status CHECK (status IN ('POSTED', 'REVERSED')),
    CONSTRAINT journal_entries_total_positive CHECK (total > 0)
);
CREATE INDEX journal_entries_date_idx ON accounting.journal_entries (entry_date DESC, id DESC);
CREATE INDEX journal_entries_source_idx ON accounting.journal_entries (source_type, source_id);
-- one live posting per business document (a reversal has reversal_of_id set)
CREATE UNIQUE INDEX journal_entries_one_per_source ON accounting.journal_entries (source_type, source_id)
    WHERE source_id IS NOT NULL AND reversal_of_id IS NULL AND status = 'POSTED' AND source_type <> 'MANUAL';

CREATE TABLE accounting.journal_lines (
    id          bigint GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    entry_id    bigint        NOT NULL REFERENCES accounting.journal_entries (id),
    line_no     int           NOT NULL,
    account_id  bigint        NOT NULL REFERENCES accounting.accounts (id),
    debit       numeric(15,2) NOT NULL DEFAULT 0,
    credit      numeric(15,2) NOT NULL DEFAULT 0,
    -- copied from the entry so ledgers and the trial balance read one table
    entry_date  date          NOT NULL,
    branch_id   bigint        NOT NULL,
    party_type  varchar(10),
    party_id    bigint,
    memo        varchar(200),
    CONSTRAINT journal_lines_nonneg CHECK (debit >= 0 AND credit >= 0),
    CONSTRAINT journal_lines_one_side CHECK ((debit > 0 AND credit = 0) OR (credit > 0 AND debit = 0)),
    CONSTRAINT journal_lines_party CHECK ((party_type IS NULL AND party_id IS NULL)
        OR (party_type IN ('CUSTOMER', 'SUPPLIER', 'COURIER') AND party_id IS NOT NULL)),
    CONSTRAINT journal_lines_uq UNIQUE (entry_id, line_no)
);
CREATE INDEX journal_lines_account_date_idx ON accounting.journal_lines (account_id, entry_date);
CREATE INDEX journal_lines_party_idx ON accounting.journal_lines (party_type, party_id, entry_date)
    WHERE party_id IS NOT NULL;
CREATE INDEX journal_lines_branch_idx ON accounting.journal_lines (branch_id, entry_date);

-- Balance check, deferred to commit so lines can be inserted one by one.
CREATE FUNCTION accounting.check_entry_balanced() RETURNS trigger AS $$
DECLARE
    d numeric(15,2);
    c numeric(15,2);
    n int;
BEGIN
    SELECT coalesce(sum(debit), 0), coalesce(sum(credit), 0), count(*)
      INTO d, c, n
      FROM accounting.journal_lines WHERE entry_id = NEW.entry_id;
    IF n < 2 THEN
        RAISE EXCEPTION 'Journal entry % has fewer than two lines', NEW.entry_id;
    END IF;
    IF d <> c THEN
        RAISE EXCEPTION 'Journal entry % is not balanced: debit % <> credit %', NEW.entry_id, d, c;
    END IF;
    RETURN NULL;
END;
$$ LANGUAGE plpgsql;

CREATE CONSTRAINT TRIGGER journal_lines_balanced
    AFTER INSERT ON accounting.journal_lines
    DEFERRABLE INITIALLY DEFERRED
    FOR EACH ROW EXECUTE FUNCTION accounting.check_entry_balanced();

-- Posted lines are permanent.
CREATE FUNCTION accounting.forbid_line_change() RETURNS trigger AS $$
BEGIN
    RAISE EXCEPTION 'Posted journal lines can''t be changed or deleted; post a reversal instead';
END;
$$ LANGUAGE plpgsql;

CREATE TRIGGER journal_lines_immutable
    BEFORE UPDATE OR DELETE ON accounting.journal_lines
    FOR EACH ROW EXECUTE FUNCTION accounting.forbid_line_change();

-- Entries: only POSTED -> REVERSED (with the reversing entry's id) is allowed.
CREATE FUNCTION accounting.guard_entry_change() RETURNS trigger AS $$
BEGIN
    IF TG_OP = 'DELETE' THEN
        RAISE EXCEPTION 'Journal entries can''t be deleted; post a reversal instead';
    END IF;
    IF OLD.status = 'POSTED' AND NEW.status = 'REVERSED' AND NEW.reversed_by_id IS NOT NULL
       AND NEW.entry_no = OLD.entry_no AND NEW.entry_date = OLD.entry_date AND NEW.total = OLD.total
       AND NEW.branch_id = OLD.branch_id AND NEW.narration = OLD.narration THEN
        RETURN NEW;
    END IF;
    RAISE EXCEPTION 'Posted journal entries can''t be changed; post a reversal instead';
END;
$$ LANGUAGE plpgsql;

CREATE TRIGGER journal_entries_guard
    BEFORE UPDATE OR DELETE ON accounting.journal_entries
    FOR EACH ROW EXECUTE FUNCTION accounting.guard_entry_change();

-- ---------------------------------------------------------------- payment methods
CREATE TABLE accounting.payment_methods (
    id          bigint GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    code        varchar(20)  NOT NULL UNIQUE,
    name        varchar(60)  NOT NULL,
    account_id  bigint       NOT NULL REFERENCES accounting.accounts (id),
    kind        varchar(15)  NOT NULL,
    sort_order  int          NOT NULL DEFAULT 0,
    active      boolean      NOT NULL DEFAULT true,
    created_at  timestamp    NOT NULL,
    updated_at  timestamp    NOT NULL,
    created_by  varchar(60)  NOT NULL,
    updated_by  varchar(60)  NOT NULL,
    ip_address  varchar(45),
    CONSTRAINT payment_methods_kind CHECK (kind IN ('CASH', 'CARD', 'WALLET', 'BANK', 'CREDIT', 'STORE_CREDIT'))
);

-- ---------------------------------------------------------------- seed chart
-- Codes: 1 assets, 2 liabilities, 3 equity, 4 income, 5 cost of sales, 6 expenses.
-- system_key marks accounts the automatic postings use; they can be renamed, not removed.
CREATE TEMP TABLE coa_seed (code text, name text, type text, side text, parent text, postable boolean, sys text);
INSERT INTO coa_seed VALUES
 ('1000','Assets','ASSET','DEBIT',NULL,false,NULL),
 ('1100','Current assets','ASSET','DEBIT','1000',false,NULL),
 ('1110','Cash in hand','ASSET','DEBIT','1100',true,'CASH'),
 ('1120','Bank account','ASSET','DEBIT','1100',true,'BANK'),
 ('1130','JazzCash wallet','ASSET','DEBIT','1100',true,'JAZZCASH'),
 ('1131','Easypaisa wallet','ASSET','DEBIT','1100',true,'EASYPAISA'),
 ('1140','Card payments receivable','ASSET','DEBIT','1100',true,'CARD_RECEIVABLE'),
 ('1150','Accounts receivable (customers)','ASSET','DEBIT','1100',true,'ACCOUNTS_RECEIVABLE'),
 ('1160','Courier COD receivable','ASSET','DEBIT','1100',true,'COD_RECEIVABLE'),
 ('1165','Online payment gateway receivable','ASSET','DEBIT','1100',true,'GATEWAY_RECEIVABLE'),
 ('1170','Inventory','ASSET','DEBIT','1100',true,'INVENTORY'),
 ('1175','Inventory in transit','ASSET','DEBIT','1100',true,'INVENTORY_TRANSIT'),
 ('1180','Advances and prepayments','ASSET','DEBIT','1100',true,NULL),
 ('1200','Fixed assets','ASSET','DEBIT','1000',false,NULL),
 ('1210','Furniture and fixtures','ASSET','DEBIT','1200',true,NULL),
 ('1220','Computers and equipment','ASSET','DEBIT','1200',true,NULL),
 ('1290','Accumulated depreciation','ASSET','CREDIT','1200',true,'ACCUMULATED_DEPRECIATION'),
 ('2000','Liabilities','LIABILITY','CREDIT',NULL,false,NULL),
 ('2100','Accounts payable (suppliers)','LIABILITY','CREDIT','2000',true,'ACCOUNTS_PAYABLE'),
 ('2110','Customer credit notes','LIABILITY','CREDIT','2000',true,'CUSTOMER_CREDIT'),
 ('2120','Customer advances','LIABILITY','CREDIT','2000',true,'CUSTOMER_ADVANCES'),
 ('2200','Sales tax payable','LIABILITY','CREDIT','2000',true,'SALES_TAX_PAYABLE'),
 ('2210','Withholding tax payable','LIABILITY','CREDIT','2000',true,'WITHHOLDING_TAX_PAYABLE'),
 ('2300','Salaries payable','LIABILITY','CREDIT','2000',true,'SALARIES_PAYABLE'),
 ('2310','Commission payable','LIABILITY','CREDIT','2000',true,'COMMISSION_PAYABLE'),
 ('3000','Equity','EQUITY','CREDIT',NULL,false,NULL),
 ('3100','Owner''s capital','EQUITY','CREDIT','3000',true,'OWNER_CAPITAL'),
 ('3200','Owner''s drawings','EQUITY','DEBIT','3000',true,'OWNER_DRAWINGS'),
 ('3300','Retained earnings','EQUITY','CREDIT','3000',true,'RETAINED_EARNINGS'),
 ('3900','Opening balance equity','EQUITY','CREDIT','3000',true,'OPENING_BALANCE'),
 ('4000','Income','INCOME','CREDIT',NULL,false,NULL),
 ('4100','Sales','INCOME','CREDIT','4000',true,'SALES'),
 ('4110','Sales returns','INCOME','DEBIT','4000',true,'SALES_RETURNS'),
 ('4120','Discounts allowed','INCOME','DEBIT','4000',true,'DISCOUNT_ALLOWED'),
 ('4200','Delivery charges income','INCOME','CREDIT','4000',true,'SHIPPING_INCOME'),
 ('4300','Other income','INCOME','CREDIT','4000',true,'OTHER_INCOME'),
 ('4310','Cash over','INCOME','CREDIT','4000',true,'CASH_OVER'),
 ('5000','Cost of sales','EXPENSE','DEBIT',NULL,false,NULL),
 ('5100','Cost of goods sold','EXPENSE','DEBIT','5000',true,'COGS'),
 ('5200','Stock shortage and write-off','EXPENSE','DEBIT','5000',true,'STOCK_SHORTAGE'),
 ('5210','Stock excess found','EXPENSE','CREDIT','5000',true,'STOCK_EXCESS'),
 ('6000','Expenses','EXPENSE','DEBIT',NULL,false,NULL),
 ('6100','Rent','EXPENSE','DEBIT','6000',true,NULL),
 ('6110','Salaries and wages','EXPENSE','DEBIT','6000',true,'SALARIES'),
 ('6120','Electricity, gas and water','EXPENSE','DEBIT','6000',true,NULL),
 ('6130','Salesman commission','EXPENSE','DEBIT','6000',true,'COMMISSION_EXPENSE'),
 ('6140','Courier charges','EXPENSE','DEBIT','6000',true,'COURIER_CHARGES'),
 ('6150','Payment gateway and card fees','EXPENSE','DEBIT','6000',true,'GATEWAY_FEES'),
 ('6160','Bank charges','EXPENSE','DEBIT','6000',true,'BANK_CHARGES'),
 ('6170','Cash short','EXPENSE','DEBIT','6000',true,'CASH_SHORT'),
 ('6180','Rounding difference','EXPENSE','DEBIT','6000',true,'ROUND_OFF'),
 ('6190','Depreciation','EXPENSE','DEBIT','6000',true,'DEPRECIATION'),
 ('6200','Packaging and supplies','EXPENSE','DEBIT','6000',true,NULL),
 ('6210','Marketing and advertising','EXPENSE','DEBIT','6000',true,NULL),
 ('6900','Miscellaneous expenses','EXPENSE','DEBIT','6000',true,NULL);

INSERT INTO accounting.accounts (code, name, type, normal_side, is_postable, system_key,
                                 created_at, updated_at, created_by, updated_by)
SELECT code, name, type, side, postable, sys, now(), now(), 'system', 'system' FROM coa_seed ORDER BY code;

UPDATE accounting.accounts a SET parent_id = p.id
  FROM coa_seed s JOIN accounting.accounts p ON p.code = s.parent
 WHERE a.code = s.code AND s.parent IS NOT NULL;

DROP TABLE coa_seed;

INSERT INTO accounting.payment_methods (code, name, account_id, kind, sort_order, created_at, updated_at, created_by, updated_by)
SELECT m.code, m.name, a.id, m.kind, m.sort_order, now(), now(), 'system', 'system'
  FROM (VALUES
    ('CASH',          'Cash',               'CASH',                'CASH',         1),
    ('CARD',          'Card',               'CARD_RECEIVABLE',     'CARD',         2),
    ('JAZZCASH',      'JazzCash',           'JAZZCASH',            'WALLET',       3),
    ('EASYPAISA',     'Easypaisa',          'EASYPAISA',           'WALLET',       4),
    ('BANK_TRANSFER', 'Bank transfer',      'BANK',                'BANK',         5),
    ('CREDIT',        'On account',         'ACCOUNTS_RECEIVABLE', 'CREDIT',       6),
    ('STORE_CREDIT',  'Store credit note',  'CUSTOMER_CREDIT',     'STORE_CREDIT', 7)
  ) AS m(code, name, sys, kind, sort_order)
  JOIN accounting.accounts a ON a.system_key = m.sys;

-- Pakistani fiscal year starts in July.
INSERT INTO core.settings (key, value, created_at, updated_at, created_by, updated_by)
VALUES ('accounting.fiscal-year-start-month', '7', now(), now(), 'system', 'system');

-- ---------------------------------------------------------------- permissions
INSERT INTO auth.permissions (code, module, description) VALUES
 ('accounting.periods.reopen', 'accounting', 'Reopen a closed month');
-- reopen stays with ADMIN only (implicit).
