package com.pos.accounting.dto.request;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

@Schema(description = "New account under a header account; type and normal side come from the parent. Code and parent can't change later.")
public record AccountRequest(
        @Schema(example = "6220") @Pattern(regexp = "^[0-9]{4,10}$", message = "4 to 10 digits") String code,
        @NotBlank @Size(max = 100) String name,
        Long parentId,
        Boolean postable,
        Boolean active) {}
