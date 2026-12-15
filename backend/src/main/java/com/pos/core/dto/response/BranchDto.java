package com.pos.core.dto.response;

import com.pos.core.entity.Branch;
import io.swagger.v3.oas.annotations.media.Schema;

@Schema(description = "A shop of the business")
public record BranchDto(long id, String code, String name, String address, String phone, boolean active) {

    public static BranchDto of(Branch b) {
        return new BranchDto(b.getId(), b.getCode(), b.getName(), b.getAddress(), b.getPhone(), b.isActive());
    }
}
