package com.pos.accounting.dto.response;

import com.pos.accounting.entity.PaymentMethod;

public record PaymentMethodDto(long id, String code, String name, long accountId, String accountName, String kind,
        int sortOrder, boolean active) {

    public static PaymentMethodDto of(PaymentMethod m, String accountName) {
        return new PaymentMethodDto(m.getId(), m.getCode(), m.getName(), m.getAccountId(), accountName, m.getKind(),
                m.getSortOrder(), m.isActive());
    }
}
