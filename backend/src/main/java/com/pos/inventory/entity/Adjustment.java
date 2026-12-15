package com.pos.inventory.entity;

import com.pos.common.persistence.AuditableEntity;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.math.BigDecimal;
import java.time.LocalDate;
import lombok.Getter;
import lombok.Setter;

/** Opening stock, damage, corrections and approved counts. */
@Getter
@Setter
@Entity
@Table(name = "adjustments", schema = "inventory")
public class Adjustment extends AuditableEntity {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "adjustment_no", nullable = false, length = 40, updatable = false)
    private String adjustmentNo;

    @Column(name = "branch_id", nullable = false, updatable = false)
    private Long branchId;

    @Column(name = "adjustment_date", nullable = false, updatable = false)
    private LocalDate adjustmentDate;

    @Column(name = "kind", nullable = false, length = 15, updatable = false)
    private String kind;

    @Column(name = "reason", nullable = false, length = 500)
    private String reason;

    @Column(name = "total_value", nullable = false, precision = 15, scale = 2)
    private BigDecimal totalValue;

    @Column(name = "journal_entry_id")
    private Long journalEntryId;
}
