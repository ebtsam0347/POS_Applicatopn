package com.pos.core.repository;

import com.pos.core.entity.AuditLogEntry;
import java.time.LocalDateTime;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface AuditLogRepository extends JpaRepository<AuditLogEntry, Long> {

    @Query("""
            select a from AuditLogEntry a
            where (:actor = '' or a.actor = :actor)
              and (:actionPrefix = '' or a.action like concat(:actionPrefix, '%'))
              and (:entityType = '' or a.entityType = :entityType)
              and (:entityId = '' or a.entityId = :entityId)
              and a.occurredAt >= :from and a.occurredAt < :to
            order by a.occurredAt desc, a.id desc
            """)
    Page<AuditLogEntry> search(@Param("actor") String actor,
                               @Param("actionPrefix") String actionPrefix,
                               @Param("entityType") String entityType,
                               @Param("entityId") String entityId,
                               @Param("from") LocalDateTime from,
                               @Param("to") LocalDateTime to,
                               Pageable pageable);
}
