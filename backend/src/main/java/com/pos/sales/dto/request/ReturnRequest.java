package com.pos.sales.dto.request;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;
import java.util.List;

@Schema(description = """
        Pieces brought back from a bill. Refund CASH (from your drawer), STORE_CREDIT (a credit note for an
        exchange or a later visit) or ACCOUNT (off what the customer owes; bills sold to a customer only).
        A fresh idempotency key per return; resending it returns the return already saved.""")
public record ReturnRequest(
        @NotBlank @Size(max = 64) String idempotencyKey,
        @NotNull Long invoiceId,
        @NotNull @Size(min = 1, max = 200) List<@Valid Line> lines,
        @NotNull @Pattern(regexp = "CASH|STORE_CREDIT|ACCOUNT") String refundMethod,
        @NotBlank @Size(max = 300) String reason,
        @Size(max = 200) String overrideToken) {

    public record Line(@NotNull Long invoiceLineId, @Min(1) @Max(10000) int qty) {}
}
