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

/** Stock sent back to a supplier; reduces what we owe them. */
@Getter
@Setter
@Entity
@Table(name = "purchase_returns", schema = "inventory")
public class PurchaseReturn extends AuditableEntity {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "return_no", nullable = false, length = 40, updatable = false)
    private String returnNo;

    @Column(name = "branch_id", nullable = false, updatable = false)
    private Long branchId;

    @Column(name = "supplier_id", nullable = false, updatable = false)
    private Long supplierId;

    @Column(name = "purchase_id", updatable = false)
    private Long purchaseId;

    @Column(name = "return_date", nullable = false, updatable = false)
    private LocalDate returnDate;

    @Column(name = "total", nullable = false, precision = 15, scale = 2, updatable = false)
    private BigDecimal total;

    @Column(name = "reason", nullable = false, length = 500)
    private String reason;

    @Column(name = "journal_entry_id")
    private Long journalEntryId;
}
