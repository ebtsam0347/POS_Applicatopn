package com.pos.sales.entity;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.math.BigDecimal;
import lombok.Getter;
import lombok.Setter;
import org.hibernate.annotations.Immutable;

/** Money received for a bill by one payment method. Cash amount excludes the change given back. */
@Getter
@Setter
@Entity
@Immutable
@Table(name = "invoice_payments", schema = "sales")
public class InvoicePayment {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "invoice_id", nullable = false)
    private Long invoiceId;

    @Column(name = "line_no", nullable = false)
    private int lineNo;

    @Column(name = "payment_method_id", nullable = false)
    private Long paymentMethodId;

    @Column(name = "method_code", nullable = false, length = 20)
    private String methodCode;

    @Column(nullable = false, length = 15)
    private String kind;

    @Column(name = "account_id", nullable = false)
    private Long accountId;

    @Column(nullable = false)
    private BigDecimal amount;

    @Column(length = 60)
    private String reference;

    @Column(name = "credit_note_id")
    private Long creditNoteId;
}
