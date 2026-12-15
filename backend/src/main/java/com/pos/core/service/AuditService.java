package com.pos.core.service;

import com.pos.common.security.ClientInfo;
import com.pos.common.security.CurrentUser;
import com.pos.common.security.CurrentUserHolder;
import com.pos.core.entity.AuditLogEntry;
import com.pos.core.repository.AuditLogRepository;
import java.time.LocalDateTime;
import java.util.Map;
import java.util.stream.Collectors;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

/**
 * Writes the activity log. Entries are saved in their own transaction, so a
 * failed sign-in or a refused action is still recorded when the caller's own
 * transaction rolls back.
 */
@Service
@RequiredArgsConstructor
public class AuditService {

    private final AuditLogRepository repo;

    @Transactional(propagation = Propagation.REQUIRES_NEW)
    public void record(String action, String entityType, Object entityId, String reason, Map<String, ?> details) {
        record(CurrentUserHolder.actor(), action, entityType, entityId, reason, details);
    }

    @Transactional(propagation = Propagation.REQUIRES_NEW)
    public void record(String actor, String action, String entityType, Object entityId, String reason,
            Map<String, ?> details) {
        AuditLogEntry e = new AuditLogEntry();
        e.setOccurredAt(LocalDateTime.now());
        e.setActor(actor == null || actor.isBlank() ? "anonymous" : truncate(actor, 60));
        e.setAction(action);
        e.setEntityType(entityType);
        e.setEntityId(entityId == null ? null : String.valueOf(entityId));
        e.setBranchId(CurrentUserHolder.get().map(CurrentUser::branchId).filter(b -> b > 0).orElse(null));
        e.setReason(reason == null ? null : truncate(reason, 500));
        e.setDetails(details == null || details.isEmpty() ? null : toJson(details));
        e.setIpAddress(ClientInfo.ip());
        repo.save(e);
    }

    /** Small flat JSON object; values are numbers, booleans or text. */
    static String toJson(Map<String, ?> m) {
        return m.entrySet().stream()
                .map(en -> quote(en.getKey()) + ":" + value(en.getValue()))
                .collect(Collectors.joining(",", "{", "}"));
    }

    private static String value(Object v) {
        if (v == null) return "null";
        if (v instanceof Number || v instanceof Boolean) return v.toString();
        if (v instanceof Iterable<?> it) {
            StringBuilder sb = new StringBuilder("[");
            for (Object o : it) {
                if (sb.length() > 1) sb.append(',');
                sb.append(value(o));
            }
            return sb.append(']').toString();
        }
        return quote(String.valueOf(v));
    }

    private static String quote(String s) {
        StringBuilder sb = new StringBuilder("\"");
        for (char c : s.toCharArray()) {
            switch (c) {
                case '"' -> sb.append("\\\"");
                case '\\' -> sb.append("\\\\");
                case '\n' -> sb.append("\\n");
                case '\r' -> sb.append("\\r");
                case '\t' -> sb.append("\\t");
                default -> {
                    if (c < 0x20) sb.append(String.format("\\u%04x", (int) c));
                    else sb.append(c);
                }
            }
        }
        return sb.append('"').toString();
    }

    private static String truncate(String s, int max) {
        return s.length() <= max ? s : s.substring(0, max);
    }
}
