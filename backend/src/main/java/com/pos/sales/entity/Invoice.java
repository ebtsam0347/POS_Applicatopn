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
import java.time.LocalDate;

/** A bill: items sold, how it was paid, and the journal entry it posted. */
@Getter
@Setter
@Entity
@Table(name = "invoices", schema = "sales")
public class Invoice extends AuditableEntity {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "invoice_no", nullable = false, length = 40, updatable = false)
    private String invoiceNo;

    @Column(name = "idempotency_key", nullable = false, length = 64, updatable = false)
    private String idempotencyKey;

    @Column(name = "branch_id", nullable = false, updatable = false)
    private Long branchId;

    @Column(name = "shift_id", nullable = false, updatable = false)
    private Long shiftId;

    @Column(name = "invoice_date", nullable = false, updatable = false)
    private LocalDate invoiceDate;

    @Column(name = "sold_at", nullable = false, updatable = false)
    private LocalDateTime soldAt;

    @Column(nullable = false, length = 60, updatable = false)
    private String cashier;

    @Column(name = "customer_id")
    private Long customerId;

    @Column(name = "salesman_id")
    private Long salesmanId;

    @Column(nullable = false, length = 10)
    private String status = "POSTED";

    @Column(nullable = false)
    private BigDecimal gross;

    @Column(nullable = false)
    private BigDecimal discount;

    @Column(name = "round_off", nullable = false)
    private BigDecimal roundOff;

    @Column(nullable = false)
    private BigDecimal total;

    @Column(nullable = false)
    private BigDecimal tendered;

    @Column(name = "change_due", nullable = false)
    private BigDecimal changeDue;

    @Column(name = "cost_total", nullable = false)
    private BigDecimal costTotal;

    @Column(nullable = false)
    private BigDecimal commission;

    @Column(name = "discount_approved_by", length = 60)
    private String discountApprovedBy;

    @Column(length = 500)
    private String notes;

    @Column(name = "journal_entry_id")
    private Long journalEntryId;

    @Column(name = "voided_at")
    private LocalDateTime voidedAt;

    @Column(name = "voided_by", length = 60)
    private String voidedBy;

    @Column(name = "void_approved_by", length = 60)
    private String voidApprovedBy;

    @Column(name = "void_reason", length = 300)
    private String voidReason;

    @Column(name = "void_entry_id")
    private Long voidEntryId;
}
