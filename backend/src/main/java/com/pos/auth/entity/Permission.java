package com.pos.auth.entity;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import lombok.Getter;

/** Catalog row; written only by Flyway. */
@Getter
@Entity
@Table(name = "permissions", schema = "auth")
public class Permission {

    @Id
    @Column(length = 80)
    private String code;

    @Column(nullable = false, length = 30)
    private String module;

    @Column(nullable = false, length = 200)
    private String description;
}
