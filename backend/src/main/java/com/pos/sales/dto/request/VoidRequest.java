package com.pos.sales.dto.request;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

@Schema(description = "Cancel a whole bill from the shift that is still open, e.g. rung up by mistake.")
public record VoidRequest(@NotBlank @Size(max = 300) String reason, @Size(max = 200) String overrideToken) {}
