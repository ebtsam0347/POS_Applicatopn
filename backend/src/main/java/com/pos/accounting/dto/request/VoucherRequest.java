package com.pos.accounting.dto.request;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.Valid;
import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;

@Schema(description = "Manual journal voucher, e.g. rent paid or owner's drawings. Debits must equal credits.")
public record VoucherRequest(
        @NotNull LocalDate date,
        @NotBlank @Size(max = 500) String narration,
        @Size(max = 80) String reference,
        @NotNull @Size(min = 2, max = 100) List<@Valid Line> lines) {

    public record Line(
            @NotNull Long accountId,
            @DecimalMin("0") BigDecimal debit,
            @DecimalMin("0") BigDecimal credit,
            @Schema(example = "SUPPLIER") String partyType,
            Long partyId,
            @Size(max = 200) String memo) {}
}
