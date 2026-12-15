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

/** Pieces brought back from a bill, refunded in cash, as a credit note or off the customer's account. */
@Getter
@Setter
@Entity
@Table(name = "returns", schema = "sales")
public class SaleReturn extends AuditableEntity {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "return_no", nullable = false, length = 40, updatable = false)
    private String returnNo;

    @Column(name = "idempotency_key", nullable = false, length = 64, updatable = false)
    private String idempotencyKey;

    @Column(name = "branch_id", nullable = false, updatable = false)
    private Long branchId;

    @Column(name = "shift_id", updatable = false)
    private Long shiftId;

    @Column(name = "invoice_id", nullable = false, updatable = false)
    private Long invoiceId;

    @Column(name = "customer_id", updatable = false)
    private Long customerId;

    @Column(name = "return_date", nullable = false, updatable = false)
    private LocalDate returnDate;

    @Column(name = "returned_at", nullable = false, updatable = false)
    private LocalDateTime returnedAt;

    @Column(nullable = false, length = 60, updatable = false)
    private String cashier;

    @Column(nullable = false)
    private BigDecimal gross;

    @Column(nullable = false)
    private BigDecimal discount;

    @Column(name = "round_off", nullable = false)
    private BigDecimal roundOff;

    @Column(nullable = false)
    private BigDecimal total;

    @Column(name = "cost_total", nullable = false)
    private BigDecimal costTotal;

    @Column(name = "refund_method", nullable = false, length = 15, updatable = false)
    private String refundMethod;

    @Column(name = "credit_note_id")
    private Long creditNoteId;

    @Column(nullable = false, length = 300, updatable = false)
    private String reason;

    @Column(name = "approved_by", length = 60)
    private String approvedBy;

    @Column(name = "journal_entry_id")
    private Long journalEntryId;
}
