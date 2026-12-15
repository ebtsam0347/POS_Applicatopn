package com.pos.accounting.entity;

import com.pos.common.persistence.AuditableEntity;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import lombok.Getter;
import lombok.Setter;

/**
 * One account of the chart. Only postable (leaf) accounts take journal lines;
 * header accounts only group. A system key marks accounts automatic postings use.
 */
@Getter
@Setter
@Entity
@Table(name = "accounts", schema = "accounting")
public class Account extends AuditableEntity {

    public enum Type { ASSET, LIABILITY, EQUITY, INCOME, EXPENSE }

    public enum Side { DEBIT, CREDIT }

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(nullable = false, length = 10, updatable = false)
    private String code;

    @Column(nullable = false, length = 100)
    private String name;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 10, updatable = false)
    private Type type;

    @Enumerated(EnumType.STRING)
    @Column(name = "normal_side", nullable = false, length = 6)
    private Side normalSide;

    @Column(name = "parent_id")
    private Long parentId;

    @Column(name = "is_postable", nullable = false, updatable = false)
    private boolean postable;

    @Column(name = "system_key", length = 40, updatable = false)
    private String systemKey;

    @Column(nullable = false)
    private boolean active = true;
}
