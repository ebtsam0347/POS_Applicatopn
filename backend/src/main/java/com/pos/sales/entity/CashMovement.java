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

/** Cash paid into or out of a drawer during a shift (float top-up, petty expense, bank deposit). */
@Getter
@Setter
@Entity
@Table(name = "cash_movements", schema = "sales")
public class CashMovement extends AuditableEntity {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "movement_no", nullable = false, length = 40, updatable = false)
    private String movementNo;

    @Column(name = "shift_id", nullable = false, updatable = false)
    private Long shiftId;

    @Column(name = "branch_id", nullable = false, updatable = false)
    private Long branchId;

    @Column(nullable = false, length = 3, updatable = false)
    private String direction;

    @Column(nullable = false, updatable = false)
    private BigDecimal amount;

    @Column(name = "account_id", nullable = false, updatable = false)
    private Long accountId;

    @Column(nullable = false, length = 200, updatable = false)
    private String reason;

    @Column(name = "journal_entry_id")
    private Long journalEntryId;
}
