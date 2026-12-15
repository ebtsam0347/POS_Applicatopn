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

/** A goods-received note: stock in from a supplier, owed until paid. */
@Getter
@Setter
@Entity
@Table(name = "purchases", schema = "inventory")
public class Purchase extends AuditableEntity {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "purchase_no", nullable = false, length = 40, updatable = false)
    private String purchaseNo;

    @Column(name = "branch_id", nullable = false, updatable = false)
    private Long branchId;

    @Column(name = "supplier_id", nullable = false, updatable = false)
    private Long supplierId;

    @Column(name = "supplier_invoice_no", length = 60)
    private String supplierInvoiceNo;

    @Column(name = "purchase_date", nullable = false, updatable = false)
    private LocalDate purchaseDate;

    @Column(name = "due_date", nullable = false)
    private LocalDate dueDate;

    @Column(name = "total", nullable = false, precision = 15, scale = 2, updatable = false)
    private BigDecimal total;

    @Column(name = "notes", length = 500)
    private String notes;

    @Column(name = "journal_entry_id")
    private Long journalEntryId;
}
