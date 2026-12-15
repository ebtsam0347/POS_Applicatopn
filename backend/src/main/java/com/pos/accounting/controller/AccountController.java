package com.pos.accounting.controller;

import com.pos.accounting.dto.request.AccountRequest;
import com.pos.accounting.dto.request.PaymentMethodRequest;
import com.pos.accounting.dto.response.AccountDto;
import com.pos.accounting.dto.response.PaymentMethodDto;
import com.pos.accounting.service.AccountService;
import com.pos.accounting.service.PaymentMethodService;
import com.pos.common.security.RequirePermission;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import java.util.List;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

@Tag(name = "Chart of accounts")
@RestController
@RequestMapping("/accounting")
@RequiredArgsConstructor
public class AccountController {

    private final AccountService accounts;
    private final PaymentMethodService paymentMethods;

    @Operation(summary = "Chart of accounts with today's balances (optionally one branch)")
    @GetMapping("/accounts")
    @RequirePermission("accounting.accounts.read")
    public List<AccountDto> chart(@RequestParam(required = false) Long branchId) {
        return accounts.chart(branchId);
    }

    @Operation(summary = "Add an account under a group")
    @PostMapping("/accounts")
    @ResponseStatus(HttpStatus.CREATED)
    @RequirePermission("accounting.accounts.write")
    public AccountDto create(@Valid @RequestBody AccountRequest req) {
        return accounts.create(req);
    }

    @Operation(summary = "Rename or switch off an account")
    @PutMapping("/accounts/{id}")
    @RequirePermission("accounting.accounts.write")
    public AccountDto update(@PathVariable long id, @Valid @RequestBody AccountRequest req) {
        return accounts.update(id, req);
    }

    @Operation(summary = "Payment methods and the account each one posts to (any signed-in user; the till needs them)")
    @GetMapping("/payment-methods")
    public List<PaymentMethodDto> paymentMethods() {
        return paymentMethods.list();
    }

    @Operation(summary = "Change a payment method's name, account or order")
    @PutMapping("/payment-methods/{id}")
    @RequirePermission("accounting.accounts.write")
    public PaymentMethodDto updatePaymentMethod(@PathVariable long id, @Valid @RequestBody PaymentMethodRequest req) {
        return paymentMethods.update(id, req);
    }
}
