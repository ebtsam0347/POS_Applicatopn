package com.pos.party.dto.response;

import com.pos.party.entity.Salesman;
import java.math.BigDecimal;

public record SalesmanDto(long id, String name, String phone, long branchId, BigDecimal commissionPercent,
        boolean active) {

    public static SalesmanDto of(Salesman s) {
        return new SalesmanDto(s.getId(), s.getName(), s.getPhone(), s.getBranchId(), s.getCommissionPercent(),
                s.isActive());
    }
}
