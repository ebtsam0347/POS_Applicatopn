package com.pos.core.dto.response;

import com.pos.core.entity.AuditLogEntry;
import io.swagger.v3.oas.annotations.media.Schema;
import java.time.LocalDateTime;

@Schema(description = "One line of the activity log")
public record AuditEntryDto(long id, LocalDateTime occurredAt, String actor, String action, String entityType,
        String entityId, Long branchId, String reason, String details, String ipAddress) {

    public static AuditEntryDto of(AuditLogEntry e) {
        return new AuditEntryDto(e.getId(), e.getOccurredAt(), e.getActor(), e.getAction(), e.getEntityType(),
                e.getEntityId(), e.getBranchId(), e.getReason(), e.getDetails(), e.getIpAddress());
    }
}
