package com.pos.catalog.dto.request;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

public record UpdateProductRequest(
        @NotBlank @Pattern(regexp = "^[A-Za-z0-9-]{2,30}$", message = "2 to 30 letters, digits or dashes")
        String articleCode,
        @NotBlank @Size(max = 150) String name,
        Long categoryId,
        @Size(max = 40) String season,
        @Size(max = 1000) String description,
        Boolean active) {}
