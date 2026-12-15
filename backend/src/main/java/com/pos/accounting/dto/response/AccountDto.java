package com.pos.accounting.dto.response;

import com.pos.accounting.entity.Account;
import java.math.BigDecimal;

/** balance is signed by the account's normal side: positive = normal (e.g. cash on hand). */
public record AccountDto(long id, String code, String name, String type, String normalSide, Long parentId,
        boolean postable, String systemKey, boolean active, BigDecimal balance) {

    public static AccountDto of(Account a, BigDecimal balance) {
        return new AccountDto(a.getId(), a.getCode(), a.getName(), a.getType().name(), a.getNormalSide().name(),
                a.getParentId(), a.isPostable(), a.getSystemKey(), a.isActive(), balance);
    }
}
