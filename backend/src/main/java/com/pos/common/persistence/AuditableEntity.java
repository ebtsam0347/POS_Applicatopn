package com.pos.common.persistence;

import com.pos.common.security.ClientInfo;
import com.pos.common.security.CurrentUserHolder;
import jakarta.persistence.Column;
import jakarta.persistence.MappedSuperclass;
import jakarta.persistence.PrePersist;
import jakarta.persistence.PreUpdate;
import java.time.LocalDateTime;
import lombok.Getter;

/** The five audit columns every business table carries (FSHRMS rule). */
@Getter
@MappedSuperclass
public abstract class AuditableEntity {

    @Column(name = "created_at", nullable = false, updatable = false)
    private LocalDateTime createdAt;

    @Column(name = "updated_at", nullable = false)
    private LocalDateTime updatedAt;

    @Column(name = "created_by", nullable = false, updatable = false, length = 60)
    private String createdBy;

    @Column(name = "updated_by", nullable = false, length = 60)
    private String updatedBy;

    @Column(name = "ip_address", length = 45)
    private String ipAddress;

    @PrePersist
    protected void onCreate() {
        LocalDateTime now = LocalDateTime.now();
        String who = CurrentUserHolder.actor();
        createdAt = now;
        updatedAt = now;
        createdBy = who;
        updatedBy = who;
        ipAddress = ClientInfo.ip();
    }

    @PreUpdate
    protected void onUpdate() {
        updatedAt = LocalDateTime.now();
        updatedBy = CurrentUserHolder.actor();
        ipAddress = ClientInfo.ip();
    }
}
