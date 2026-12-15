package com.pos.inventory.dto.request;

import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import java.time.LocalDate;
import java.util.List;

/** unitCost on lines: what the supplier credits per piece (default: our average cost). */
public record PurchaseReturnRequest(
        @NotNull Long supplierId,
        Long purchaseId,
        @NotNull LocalDate date,
        @NotBlank @Size(max = 500) String reason,
        @NotNull @Size(min = 1, max = 500) List<@Valid LineRequest> lines) {}
