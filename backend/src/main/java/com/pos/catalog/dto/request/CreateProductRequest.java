package com.pos.catalog.dto.request;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;
import java.math.BigDecimal;
import java.util.List;

@Schema(description = "New product. One variant is made for every size × colour; leave both empty for a product without options.")
public record CreateProductRequest(
        @Schema(example = "UG-BJ-01")
        @NotBlank @Pattern(regexp = "^[A-Za-z0-9-]{2,30}$", message = "2 to 30 letters, digits or dashes")
        String articleCode,
        @Schema(example = "Premium Full-Zip Bomber Jacket") @NotBlank @Size(max = 150) String name,
        Long categoryId,
        @Size(max = 40) String season,
        @Size(max = 1000) String description,
        @Schema(example = "[\"S\",\"M\",\"L\",\"XL\"]") @Size(max = 20) List<@Size(max = 20) String> sizes,
        @Schema(example = "[\"Black\",\"Navy\"]") @Size(max = 20) List<@Size(max = 40) String> colours,
        @Schema(example = "7000") @NotNull @DecimalMin("0") BigDecimal price,
        @Min(0) Integer reorderLevel) {}
