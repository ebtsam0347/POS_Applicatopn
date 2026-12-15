package com.pos.accounting.entity;

import com.pos.common.persistence.AuditableEntity;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import lombok.Getter;
import lombok.Setter;

/** How a customer pays (cash, card, JazzCash…) and which account the money goes to. */
@Getter
@Setter
@Entity
@Table(name = "payment_methods", schema = "accounting")
public class PaymentMethod extends AuditableEntity {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(nullable = false, length = 20, updatable = false)
    private String code;

    @Column(nullable = false, length = 60)
    private String name;

    @Column(name = "account_id", nullable = false)
    private Long accountId;

    @Column(nullable = false, length = 15, updatable = false)
    private String kind;

    @Column(name = "sort_order", nullable = false)
    private int sortOrder;

    @Column(nullable = false)
    private boolean active = true;
}
