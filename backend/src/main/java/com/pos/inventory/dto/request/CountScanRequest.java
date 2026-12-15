package com.pos.inventory.dto.request;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.Min;

@Schema(description = "Either code (scanned barcode/SKU, adds 'add' pieces, default 1) or variantId with an exact counted qty.")
public record CountScanRequest(String code, Long variantId, @Min(0) Integer countedQty, Integer add) {}
