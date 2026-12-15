package com.pos.accounting.service;

import com.pos.accounting.dto.request.PaymentMethodRequest;
import com.pos.accounting.dto.response.PaymentMethodDto;
import com.pos.accounting.entity.Account;
import com.pos.accounting.entity.PaymentMethod;
import com.pos.accounting.repository.AccountRepository;
import com.pos.accounting.repository.PaymentMethodRepository;
import com.pos.common.error.ApiException;
import com.pos.core.service.AuditService;
import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** Which account each way of paying lands in: cash → Cash in hand, JazzCash → JazzCash wallet… */
@Service
@RequiredArgsConstructor
public class PaymentMethodService {

    private final PaymentMethodRepository repo;
    private final AccountRepository accounts;
    private final AuditService audit;

    @Transactional(readOnly = true)
    public List<PaymentMethodDto> list() {
        Map<Long, String> names = accounts.findAll().stream().collect(Collectors.toMap(Account::getId, Account::getName));
        return repo.findAllByOrderBySortOrderAsc().stream().map(m -> PaymentMethodDto.of(m, names.get(m.getAccountId())))
                .toList();
    }

    @Transactional
    public PaymentMethodDto update(long id, PaymentMethodRequest req) {
        PaymentMethod m = repo.findById(id)
                .orElseThrow(() -> ApiException.notFound("PAYMENT_METHOD_NOT_FOUND", "Payment method not found."));
        Account a = accounts.findById(req.accountId())
                .orElseThrow(() -> ApiException.badRequest("ACCOUNT_NOT_FOUND", "Account not found."));
        if (!a.isPostable() || !a.isActive() || a.getType() != (m.getKind().equals("STORE_CREDIT")
                ? Account.Type.LIABILITY : Account.Type.ASSET)) {
            throw ApiException.badRequest("ACCOUNT_NOT_SUITABLE", m.getKind().equals("STORE_CREDIT")
                    ? "Store credit must land in an active liability account."
                    : "Money received must land in an active asset account (cash, bank, wallet or receivable).");
        }
        if ("CASH".equals(m.getCode()) && req.active() != null && !req.active()) {
            throw ApiException.conflict("CASH_REQUIRED", "Cash can't be switched off.");
        }
        long oldAccount = m.getAccountId();
        m.setName(req.name().trim());
        m.setAccountId(a.getId());
        if (req.sortOrder() != null) m.setSortOrder(req.sortOrder());
        if (req.active() != null) m.setActive(req.active());
        audit.record("payment-method.updated", "payment-method", m.getId(), null,
                Map.of("code", m.getCode(), "fromAccount", oldAccount, "toAccount", a.getId(), "active", m.isActive()));
        return PaymentMethodDto.of(m, a.getName());
    }

    /** For the sales module: the account a payment method posts to. */
    @Transactional(readOnly = true)
    public PaymentMethod requireActive(String code) {
        PaymentMethod m = repo.findByCode(code)
                .orElseThrow(() -> ApiException.badRequest("PAYMENT_METHOD_NOT_FOUND", "Unknown payment method " + code + "."));
        if (!m.isActive()) {
            throw ApiException.badRequest("PAYMENT_METHOD_OFF", m.getName() + " is switched off.");
        }
        return m;
    }
}
