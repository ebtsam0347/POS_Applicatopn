package com.pos.accounting.entity;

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
import org.hibernate.annotations.Immutable;

/** One debit or credit. Never updated or deleted (also enforced by a database trigger). */
@Getter
@Setter
@Immutable
@Entity
@Table(name = "journal_lines", schema = "accounting")
public class JournalLine {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "entry_id", nullable = false)
    private Long entryId;

    @Column(name = "line_no", nullable = false)
    private int lineNo;

    @Column(name = "account_id", nullable = false)
    private Long accountId;

    @Column(nullable = false, precision = 15, scale = 2)
    private BigDecimal debit;

    @Column(nullable = false, precision = 15, scale = 2)
    private BigDecimal credit;

    @Column(name = "entry_date", nullable = false)
    private LocalDate entryDate;

    @Column(name = "branch_id", nullable = false)
    private Long branchId;

    @Column(name = "party_type", length = 10)
    private String partyType;

    @Column(name = "party_id")
    private Long partyId;

    @Column(length = 200)
    private String memo;
}
