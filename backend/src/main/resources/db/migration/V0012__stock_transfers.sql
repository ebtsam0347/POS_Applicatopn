-- Phase 10b: stock sent from one branch to another. Sending takes the pieces out
-- of the sender at its average cost into Inventory in transit; receiving puts them
-- into the receiver at that same cost. Pieces that never arrive are written off at
-- the receiving branch as a stock shortage.
CREATE TABLE inventory.transfers (
    id                 bigint GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    transfer_no        varchar(40)   NOT NULL UNIQUE,
    from_branch_id     bigint        NOT NULL REFERENCES core.branches (id),
    to_branch_id       bigint        NOT NULL REFERENCES core.branches (id),
    status             varchar(10)   NOT NULL,
    note               varchar(300),
    value_sent         numeric(15,2) NOT NULL,
    value_received     numeric(15,2),
    sent_at            timestamp     NOT NULL,
    sent_by            varchar(60)   NOT NULL,
    received_at        timestamp,
    received_by        varchar(60),
    receive_note       varchar(300),
    cancelled_at       timestamp,
    cancelled_by       varchar(60),
    send_journal_id    bigint REFERENCES accounting.journal_entries (id),
    receive_journal_id bigint REFERENCES accounting.journal_entries (id),
    cancel_journal_id  bigint REFERENCES accounting.journal_entries (id),
    CONSTRAINT transfers_status CHECK (status IN ('SENT', 'RECEIVED', 'CANCELLED')),
    CONSTRAINT transfers_two_branches CHECK (from_branch_id <> to_branch_id)
);
CREATE INDEX transfers_to_idx ON inventory.transfers (to_branch_id, status);
CREATE INDEX transfers_from_idx ON inventory.transfers (from_branch_id, sent_at DESC);

CREATE TABLE inventory.transfer_lines (
    id            bigint GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    transfer_id   bigint        NOT NULL REFERENCES inventory.transfers (id),
    line_no       int           NOT NULL,
    variant_id    bigint        NOT NULL REFERENCES catalog.variants (id),
    qty_sent      int           NOT NULL,
    qty_received  int,
    unit_cost     numeric(15,4) NOT NULL,
    CONSTRAINT transfer_lines_qty CHECK (qty_sent > 0 AND (qty_received IS NULL OR qty_received BETWEEN 0 AND qty_sent))
);
CREATE INDEX transfer_lines_transfer_idx ON inventory.transfer_lines (transfer_id);
