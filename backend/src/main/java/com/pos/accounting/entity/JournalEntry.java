package com.pos.accounting.entity;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalDateTime;
import lombok.Getter;
import lombok.Setter;

/**
 * Header of one balanced posting. Written only by JournalService; the database
 * allows exactly one later change: POSTED → REVERSED.
 */
@Getter
@Setter
@Entity
@Table(name = "journal_entries", schema = "accounting")
public class JournalEntry {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "entry_no", nullable = false, length = 30, updatable = false)
    private String entryNo;

    @Column(name = "entry_date", nullable = false, updatable = false)
    private LocalDate entryDate;

    @Column(name = "branch_id", nullable = false, updatable = false)
    private Long branchId;

    @Column(name = "source_type", nullable = false, length = 30, updatable = false)
    private String sourceType;

    @Column(name = "source_id", updatable = false)
    private Long sourceId;

    @Column(length = 80, updatable = false)
    private String reference;

    @Column(nullable = false, length = 500, updatable = false)
    private String narration;

    @Column(nullable = false, length = 10)
    private String status = "POSTED";

    @Column(name = "reversal_of_id", updatable = false)
    private Long reversalOfId;

    @Column(name = "reversed_by_id")
    private Long reversedById;

    @Column(nullable = false, precision = 15, scale = 2, updatable = false)
    private BigDecimal total;

    @Column(name = "posted_at", nullable = false, updatable = false)
    private LocalDateTime postedAt;

    @Column(name = "posted_by", nullable = false, length = 60, updatable = false)
    private String postedBy;

    @Column(name = "ip_address", length = 45, updatable = false)
    private String ipAddress;
}
