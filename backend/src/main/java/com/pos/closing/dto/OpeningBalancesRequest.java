package com.pos.closing.dto;

import jakarta.validation.Valid;
import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.Digits;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;

/**
 * What the shop has and owes on the day it starts using the system. Stock is not
 * here: it comes in as opening stock (Stock → adjustments) so pieces and value agree.
 * The difference goes to Opening balance equity.
 */
public record OpeningBalancesRequest(
        @NotNull LocalDate date,
        @Valid @Size(max = 100) List<AccountLine> accounts,
        @Valid @Size(max = 2000) List<PartyLine> suppliers,
        @Valid @Size(max = 5000) List<PartyLine> customers,
        @Size(max = 300) String note) {

    /** debit for what the shop has (cash, bank, furniture); credit for what it owes or capital. */
    public record AccountLine(@NotNull Long accountId,
            @DecimalMin("0") @Digits(integer = 13, fraction = 2) BigDecimal debit,
            @DecimalMin("0") @Digits(integer = 13, fraction = 2) BigDecimal credit) {}

    /** Suppliers: what the shop owes them. Customers: what they owe the shop. */
    public record PartyLine(@NotNull Long partyId,
            @NotNull @DecimalMin(value = "0.01") @Digits(integer = 13, fraction = 2) BigDecimal amount) {}
}
