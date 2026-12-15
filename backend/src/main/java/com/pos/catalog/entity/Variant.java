package com.pos.catalog.entity;

import com.pos.common.persistence.AuditableEntity;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import jakarta.persistence.Version;
import java.math.BigDecimal;
import lombok.Getter;
import lombok.Setter;

/** One sellable size/colour of a product: it has the barcode, the SKU and the price. */
@Getter
@Setter
@Entity
@Table(name = "variants", schema = "catalog")
public class Variant extends AuditableEntity {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "product_id", nullable = false)
    private Long productId;

    @Column(nullable = false, length = 60)
    private String sku;

    @Column(nullable = false, length = 40)
    private String barcode;

    @Column(nullable = false, length = 20)
    private String size = "";

    @Column(nullable = false, length = 40)
    private String colour = "";

    @Column(nullable = false, precision = 15, scale = 2)
    private BigDecimal price;

    @Column(name = "reorder_level", nullable = false)
    private int reorderLevel;

    @Column(nullable = false)
    private boolean active = true;

    @Column(name = "shopify_variant_id", length = 60)
    private String shopifyVariantId;

    @Version
    private long version;
}
