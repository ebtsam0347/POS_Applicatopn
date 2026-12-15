package com.pos.auth.dto.response;

import com.pos.core.entity.Branch;

public record BranchRef(long id, String code, String name) {

    public static BranchRef of(Branch b) {
        return new BranchRef(b.getId(), b.getCode(), b.getName());
    }
}
