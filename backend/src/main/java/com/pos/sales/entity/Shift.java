package com.pos.sales.entity;

import com.pos.common.persistence.AuditableEntity;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.math.BigDecimal;
import java.time.LocalDateTime;
import lombok.Getter;
import lombok.Setter;

/** A cashier's drawer session: opened with a float, closed with a cash count. */
@Getter
@Setter
@Entity
@Table(name = "shifts", schema = "sales")
public class Shift extends AuditableEntity {

    public static final String OPEN = "OPEN";
    public static final String CLOSED = "CLOSED";

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "shift_no", nullable = false, length = 40, updatable = false)
    private String shiftNo;

    @Column(name = "branch_id", nullable = false, updatable = false)
    private Long branchId;

    @Column(name = "user_id", nullable = false, updatable = false)
    private Long userId;

    @Column(name = "cashier_name", nullable = false, length = 120, updatable = false)
    private String cashierName;

    @Column(nullable = false, length = 10)
    private String status = OPEN;

    @Column(name = "opened_at", nullable = false, updatable = false)
    private LocalDateTime openedAt;

    @Column(name = "opening_cash", nullable = false, updatable = false)
    private BigDecimal openingCash;

    @Column(name = "closed_at")
    private LocalDateTime closedAt;

    @Column(name = "closed_by", length = 60)
    private String closedBy;

    @Column(name = "expected_cash")
    private BigDecimal expectedCash;

    @Column(name = "counted_cash")
    private BigDecimal countedCash;

    private BigDecimal difference;

    @Column(name = "close_note", length = 500)
    private String closeNote;

    @Column(name = "journal_entry_id")
    private Long journalEntryId;
}
