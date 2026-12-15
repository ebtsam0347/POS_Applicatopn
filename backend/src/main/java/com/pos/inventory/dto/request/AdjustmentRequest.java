package com.pos.inventory.dto.request;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;
import java.time.LocalDate;
import java.util.List;

@Schema(description = "kind OPENING: first stock (positive qty, unit cost required). DAMAGE / CORRECTION: qty + found, − missing.")
public record AdjustmentRequest(
        @NotNull @Pattern(regexp = "OPENING|DAMAGE|CORRECTION") String kind,
        @NotNull LocalDate date,
        @NotBlank @Size(max = 500) String reason,
        @NotNull @Size(min = 1, max = 2000) List<@Valid LineRequest> lines) {}
