package com.pos.core.entity;

import com.pos.common.persistence.AuditableEntity;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

@Getter
@Setter
@NoArgsConstructor
@Entity
@Table(name = "settings", schema = "core")
public class Setting extends AuditableEntity {

    @Id
    @Column(length = 80)
    private String key;

    @Column(nullable = false)
    private String value;

    public Setting(String key, String value) {
        this.key = key;
        this.value = value;
    }
}
