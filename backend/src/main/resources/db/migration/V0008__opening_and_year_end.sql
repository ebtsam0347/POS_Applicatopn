-- Phase 7: opening balances and year-end close

-- One closing entry per branch per financial year. Undoing it reverses the entry
-- and marks the row UNDONE, so the year can be closed again.
CREATE TABLE accounting.year_ends (
    id                bigint GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    branch_id         bigint        NOT NULL REFERENCES core.branches (id),
    start_date        date          NOT NULL,
    end_date          date          NOT NULL,
    income            numeric(15,2) NOT NULL,
    expenses          numeric(15,2) NOT NULL,
    profit            numeric(15,2) NOT NULL,
    journal_entry_id  bigint        REFERENCES accounting.journal_entries (id),
    status            varchar(10)   NOT NULL DEFAULT 'POSTED',
    closed_at         timestamp     NOT NULL,
    closed_by         varchar(60)   NOT NULL,
    undone_at         timestamp,
    undone_by         varchar(60),
    undo_reason       varchar(300),
    CONSTRAINT year_ends_status CHECK (status IN ('POSTED', 'UNDONE')),
    CONSTRAINT year_ends_range CHECK (end_date > start_date)
);
CREATE UNIQUE INDEX year_ends_one_live ON accounting.year_ends (branch_id, start_date) WHERE status = 'POSTED';

INSERT INTO auth.permissions (code, module, description) VALUES
 ('accounting.opening.write', 'accounting', 'Enter opening balances when starting to use the system'),
 ('accounting.year-end.close', 'accounting', 'Close a financial year (and undo it)');

INSERT INTO auth.role_permissions (role_id, permission_code)
SELECT r.id, 'accounting.opening.write' FROM auth.roles r WHERE r.code = 'ACCOUNTANT';

-- Pakistan's tax year runs July to June; change in Shop settings if yours is January to December.
INSERT INTO core.settings (key, value, created_at, updated_at, created_by, updated_by) VALUES
 ('accounting.year-start-month', '7', now(), now(), 'system', 'system');
