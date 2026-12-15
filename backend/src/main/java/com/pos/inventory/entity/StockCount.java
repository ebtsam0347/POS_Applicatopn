package com.pos.inventory.entity;

import com.pos.common.persistence.AuditableEntity;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.time.LocalDateTime;
import lombok.Getter;
import lombok.Setter;

/** A physical count; approving it books the differences. */
@Getter
@Setter
@Entity
@Table(name = "stock_counts", schema = "inventory")
public class StockCount extends AuditableEntity {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "count_no", nullable = false, length = 40, updatable = false)
    private String countNo;

    @Column(name = "branch_id", nullable = false, updatable = false)
    private Long branchId;

    @Column(name = "status", nullable = false, length = 10)
    private String status;

    @Column(name = "notes", length = 500)
    private String notes;

    @Column(name = "category_id", updatable = false)
    private Long categoryId;

    @Column(name = "adjustment_id")
    private Long adjustmentId;

    @Column(name = "approved_at")
    private LocalDateTime approvedAt;

    @Column(name = "approved_by", length = 60)
    private String approvedBy;
}
