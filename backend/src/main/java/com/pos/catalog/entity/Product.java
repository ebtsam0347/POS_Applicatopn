package com.pos.catalog.entity;

import com.pos.common.persistence.AuditableEntity;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import lombok.Getter;
import lombok.Setter;

/** An article, e.g. "Premium Full-Zip Bomber Jacket". Sizes and colours are its variants. */
@Getter
@Setter
@Entity
@Table(name = "products", schema = "catalog")
public class Product extends AuditableEntity {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "article_code", nullable = false, length = 30)
    private String articleCode;

    @Column(nullable = false, length = 150)
    private String name;

    @Column(name = "category_id")
    private Long categoryId;

    @Column(length = 40)
    private String season;

    @Column(length = 1000)
    private String description;

    @Column(nullable = false)
    private boolean active = true;

    @Column(name = "shopify_product_id", length = 60)
    private String shopifyProductId;
}
