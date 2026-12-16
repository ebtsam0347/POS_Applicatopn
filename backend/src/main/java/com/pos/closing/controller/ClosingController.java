package com.pos.closing.controller;

import com.pos.accounting.dto.response.JournalEntryDto;
import com.pos.closing.dto.OpeningBalancesRequest;
import com.pos.closing.dto.OpeningStatusDto;
import com.pos.closing.dto.ReadinessDto;
import com.pos.closing.dto.YearDto;
import com.pos.closing.service.OpeningBalanceService;
import com.pos.closing.service.ReadinessService;
import com.pos.closing.service.YearEndService;
import com.pos.common.security.RequirePermission;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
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
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

@Tag(name = "Setup and year-end")
@RestController
@RequestMapping("/setup")
@RequiredArgsConstructor
public class ClosingController {

    private final OpeningBalanceService opening;
    private final YearEndService yearEnd;
    private final ReadinessService readiness;

    public record DateRequest(@jakarta.validation.constraints.NotNull LocalDate date) {}

    public record UndoRequest(@NotBlank @Size(max = 300) String reason) {}

    @Operation(summary = "Go-live checklist")
    @GetMapping("/readiness")
    @RequirePermission("settings.write")
    public ReadinessDto readiness() {
        return readiness.check();
    }

    @Operation(summary = "Opening entries posted so far and what is left in Opening balance equity")
    @GetMapping("/opening")
    @RequirePermission("accounting.opening.write")
    public OpeningStatusDto openingStatus() {
        return opening.status();
    }

    @Operation(summary = "Post opening balances (cash, bank, other accounts, suppliers, customers)")
    @PostMapping("/opening")
    @ResponseStatus(HttpStatus.CREATED)
    @RequirePermission("accounting.opening.write")
    public JournalEntryDto postOpening(@Valid @RequestBody OpeningBalancesRequest req) {
        return opening.post(req);
    }

    @Operation(summary = "Move what is in Opening balance equity to Owner's capital")
    @PostMapping("/opening/move-to-capital")
    @ResponseStatus(HttpStatus.CREATED)
    @RequirePermission("accounting.opening.write")
    public JournalEntryDto moveToCapital(@Valid @RequestBody DateRequest req) {
        return opening.moveToCapital(req.date());
    }

    @Operation(summary = "Financial years with their profit and whether they are closed")
    @GetMapping("/years")
    @RequirePermission("accounting.reports.read")
    public List<YearDto> years() {
        return yearEnd.years();
    }

    @Operation(summary = "Close a financial year: profit to retained earnings, months locked")
    @PostMapping("/years/{start}/close")
    @RequirePermission("accounting.year-end.close")
    public YearDto close(@PathVariable @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate start) {
        return yearEnd.close(start);
    }

    @Operation(summary = "Undo a year-end close (reopen its last month first)")
    @PostMapping("/years/{start}/undo")
    @RequirePermission("accounting.year-end.close")
    public YearDto undo(@PathVariable @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate start,
            @Valid @RequestBody UndoRequest req) {
        return yearEnd.undo(start, req.reason());
    }
}
