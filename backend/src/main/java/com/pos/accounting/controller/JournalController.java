package com.pos.accounting.controller;

import com.pos.accounting.dto.request.ReverseRequest;
import com.pos.accounting.dto.request.VoucherRequest;
import com.pos.accounting.dto.response.JournalEntryDto;
import com.pos.accounting.dto.response.PeriodDto;
import com.pos.accounting.service.JournalService;
import com.pos.accounting.service.PeriodService;
import com.pos.common.security.RequirePermission;
import com.pos.common.web.PageResponse;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import java.time.LocalDate;
import java.util.List;
import lombok.RequiredArgsConstructor;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

@Tag(name = "Journal")
@RestController
@RequestMapping("/accounting")
@RequiredArgsConstructor
public class JournalController {

    private final JournalService journal;
    private final PeriodService periods;

    @Operation(summary = "Day book: journal entries in a date range")
    @GetMapping("/journal")
    @RequirePermission("accounting.journals.read")
    public PageResponse<JournalEntryDto> search(
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate from,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate to,
            @RequestParam(required = false) String sourceType,
            @RequestParam(required = false) Long branchId,
            @RequestParam(required = false) String q,
            @RequestParam(defaultValue = "0") int page, @RequestParam(defaultValue = "50") int size) {
        LocalDate end = to == null ? LocalDate.now() : to;
        LocalDate start = from == null ? end.withDayOfMonth(1) : from;
        return journal.search(start, end, sourceType, branchId, q, page, size);
    }

    @Operation(summary = "One entry with its lines")
    @GetMapping("/journal/{id}")
    @RequirePermission("accounting.journals.read")
    public JournalEntryDto get(@PathVariable long id) {
        return journal.get(id);
    }

    @Operation(summary = "Post a manual journal voucher")
    @PostMapping("/journal")
    @ResponseStatus(HttpStatus.CREATED)
    @RequirePermission("accounting.journals.write")
    public JournalEntryDto postVoucher(@Valid @RequestBody VoucherRequest req) {
        return journal.postVoucher(req);
    }

    @Operation(summary = "Reverse an entry (posts its mirror image; the original stays, marked reversed)")
    @PostMapping("/journal/{id}/reverse")
    @ResponseStatus(HttpStatus.CREATED)
    @RequirePermission("accounting.journals.write")
    public JournalEntryDto reverse(@PathVariable long id, @Valid @RequestBody ReverseRequest req) {
        return journal.reverse(id, req.reason(), req.date());
    }

    @Operation(summary = "Months and whether they are open")
    @GetMapping("/periods")
    @RequirePermission("accounting.journals.read")
    public List<PeriodDto> periods() {
        return periods.list();
    }

    @Operation(summary = "Close a month that has ended")
    @PostMapping("/periods/{year}/{month}/close")
    @RequirePermission("accounting.periods.close")
    public PeriodDto close(@PathVariable int year, @PathVariable int month) {
        return periods.close(year, month);
    }

    @Operation(summary = "Reopen a closed month (admin)")
    @PostMapping("/periods/{year}/{month}/reopen")
    @RequirePermission("accounting.periods.reopen")
    public PeriodDto reopen(@PathVariable int year, @PathVariable int month, @RequestParam String reason) {
        return periods.reopen(year, month, reason);
    }
}
