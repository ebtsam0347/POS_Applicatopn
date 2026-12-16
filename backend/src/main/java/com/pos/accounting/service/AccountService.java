package com.pos.accounting.service;

import com.pos.accounting.dto.request.AccountRequest;
import com.pos.accounting.dto.response.AccountDto;
import com.pos.accounting.entity.Account;
import com.pos.accounting.repository.AccountRepository;
import com.pos.accounting.repository.JournalLineRepository;
import com.pos.common.error.ApiException;
import com.pos.core.service.AuditService;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** Chart of accounts. Other modules find their accounts by system key, never by code or name. */
@Service
@RequiredArgsConstructor
public class AccountService {

    private final AccountRepository repo;
    private final JournalLineRepository lines;
    private final ReportService reports;
    private final AuditService audit;

    /** Whole chart with balances as of today; header balances are the sum of their children. */
    @Transactional(readOnly = true)
    public List<AccountDto> chart(Long branchId) {
        List<Account> all = repo.findAllByOrderByCodeAsc();
        Map<Long, BigDecimal> own = reports.signedBalances(LocalDate.now(), branchId);
        Map<Long, BigDecimal> total = new HashMap<>(own);
        // roll leaf balances up the tree; a child's sign is relative to its own normal side
        for (Account a : all) {
            BigDecimal bal = own.getOrDefault(a.getId(), BigDecimal.ZERO);
            if (bal.signum() == 0) continue;
            Long parent = a.getParentId();
            while (parent != null) {
                Account p = find(all, parent);
                BigDecimal contribution = p.getNormalSide() == a.getNormalSide() ? bal : bal.negate();
                total.merge(parent, contribution, BigDecimal::add);
                parent = p.getParentId();
            }
        }
        return all.stream().map(a -> AccountDto.of(a, total.getOrDefault(a.getId(), BigDecimal.ZERO))).toList();
    }

    @Transactional(readOnly = true)
    public Account require(long id) {
        return repo.findById(id).orElseThrow(() -> ApiException.notFound("ACCOUNT_NOT_FOUND", "Account not found."));
    }

    /** Every account, by code. */
    @Transactional(readOnly = true)
    public List<Account> all() {
        return repo.findAllByOrderByCodeAsc();
    }

    /** For automatic postings (sales, purchases…). */
    @Transactional(readOnly = true)
    public Account bySystemKey(String key) {
        return repo.findBySystemKey(key)
                .orElseThrow(() -> new IllegalStateException("System account missing: " + key));
    }

    @Transactional
    public AccountDto create(AccountRequest req) {
        if (req.code() == null || req.parentId() == null) {
            throw ApiException.badRequest("ACCOUNT_CODE_AND_PARENT", "Code and parent account are required.");
        }
        if (repo.findByCode(req.code()).isPresent()) {
            throw ApiException.conflict("ACCOUNT_CODE_TAKEN", "Another account already uses code " + req.code() + ".");
        }
        Account parent = require(req.parentId());
        if (parent.isPostable()) {
            throw ApiException.badRequest("PARENT_NOT_HEADER", "New accounts go under a header (group) account.");
        }
        Account a = new Account();
        a.setCode(req.code());
        a.setName(req.name().trim());
        a.setType(parent.getType());
        a.setNormalSide(parent.getNormalSide());
        a.setParentId(parent.getId());
        a.setPostable(req.postable() == null || req.postable());
        repo.save(a);
        audit.record("account.created", "account", a.getId(), null, Map.of("code", a.getCode(), "name", a.getName()));
        return AccountDto.of(a, BigDecimal.ZERO);
    }

    @Transactional
    public AccountDto update(long id, AccountRequest req) {
        Account a = require(id);
        if (req.code() != null && !req.code().equals(a.getCode())) {
            throw ApiException.badRequest("ACCOUNT_CODE_FIXED", "An account code can't be changed.");
        }
        a.setName(req.name().trim());
        if (req.active() != null && req.active() != a.isActive()) {
            if (!req.active() && a.getSystemKey() != null) {
                throw ApiException.conflict("SYSTEM_ACCOUNT", "This account is used by automatic postings and must stay active.");
            }
            if (!req.active() && !a.isPostable() && repo.findAllByOrderByCodeAsc().stream()
                    .anyMatch(c -> a.getId().equals(c.getParentId()) && c.isActive())) {
                throw ApiException.conflict("HEADER_HAS_ACTIVE_CHILDREN", "Switch off the accounts under it first.");
            }
            a.setActive(req.active());
        }
        audit.record("account.updated", "account", a.getId(), null, Map.of("name", a.getName(), "active", a.isActive()));
        return AccountDto.of(a, BigDecimal.ZERO);
    }

    boolean hasPostings(long accountId) {
        return lines.existsByAccountId(accountId);
    }

    private static Account find(List<Account> all, long id) {
        return all.stream().filter(x -> x.getId() == id).findFirst().orElseThrow();
    }
}
