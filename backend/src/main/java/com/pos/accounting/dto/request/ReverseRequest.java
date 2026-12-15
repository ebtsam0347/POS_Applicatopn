package com.pos.accounting.dto.request;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
import java.time.LocalDate;

/** date: when the reversal is posted (default today; must be in an open month). */
public record ReverseRequest(@NotBlank @Size(max = 300) String reason, LocalDate date) {}
