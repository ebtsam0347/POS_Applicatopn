package com.pos.core.controller;

import com.pos.common.security.RequirePermission;
import com.pos.common.web.PageResponse;
import com.pos.core.dto.response.AuditEntryDto;
import com.pos.core.repository.AuditLogRepository;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import java.time.LocalDate;
import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.PageRequest;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

@Tag(name = "Activity log")
@RestController
@RequestMapping("/audit")
@RequiredArgsConstructor
public class AuditController {

    private final AuditLogRepository repo;

    @Operation(summary = "Search the activity log. action=login. gives the login history.")
    @GetMapping
    @RequirePermission("audit.read")
    @Transactional(readOnly = true)
    public PageResponse<AuditEntryDto> search(
            @RequestParam(required = false) String actor,
            @RequestParam(required = false) String action,
            @RequestParam(required = false) String entityType,
            @RequestParam(required = false) String entityId,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate from,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate to,
            @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "50") int size) {
        LocalDate start = from == null ? LocalDate.now().minusDays(30) : from;
        LocalDate end = to == null ? LocalDate.now() : to;
        return PageResponse.of(repo.search(orEmpty(actor), orEmpty(action), orEmpty(entityType),
                        orEmpty(entityId), start.atStartOfDay(), end.plusDays(1).atStartOfDay(),
                        PageRequest.of(Math.max(page, 0), Math.min(Math.max(size, 1), 200))),
                AuditEntryDto::of);
    }

    private static String orEmpty(String s) {
        return s == null ? "" : s.trim();
    }
}
