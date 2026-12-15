package com.pos.inventory.entity;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.math.BigDecimal;
import lombok.Getter;
import lombok.Setter;

@Getter
@Setter
@Entity
@Table(name = "adjustment_lines", schema = "inventory")
public class AdjustmentLine {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "adjustment_id", nullable = false)
    private Long adjustmentId;

    @Column(name = "line_no", nullable = false)
    private int lineNo;

    @Column(name = "variant_id", nullable = false)
    private Long variantId;

    @Column(name = "qty_change", nullable = false)
    private int qtyChange;

    @Column(name = "unit_cost", nullable = false, precision = 15, scale = 4)
    private BigDecimal unitCost;

    @Column(name = "value", nullable = false, precision = 15, scale = 2)
    private BigDecimal value;
}
