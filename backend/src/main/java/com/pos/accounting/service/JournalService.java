package com.pos.accounting.service;

import com.pos.accounting.dto.request.VoucherRequest;
import com.pos.accounting.dto.response.JournalEntryDto;
import com.pos.accounting.entity.Account;
import com.pos.accounting.entity.JournalEntry;
import com.pos.accounting.entity.JournalLine;
import com.pos.accounting.repository.AccountRepository;
import com.pos.accounting.repository.JournalEntryRepository;
import com.pos.accounting.repository.JournalLineRepository;
import com.pos.common.error.ApiException;
import com.pos.common.security.ClientInfo;
import com.pos.common.security.CurrentUserHolder;
import com.pos.common.web.PageResponse;
import com.pos.core.repository.BranchRepository;
import com.pos.core.service.AuditService;
import com.pos.core.service.SequenceService;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.Function;
import java.util.stream.Collectors;
import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.PageRequest;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * The only writer of journal entries. Every posting — manual vouchers now, and
 * sales, purchases and payments in later phases — goes through {@link #post}.
 *
 * <p>Rules: at least two lines; each line is a positive debit or a positive
 * credit, never both; total debits equal total credits; only active postable
 * accounts; the month must be open. The database checks the same balance rule
 * at commit and refuses any change to posted lines.
 */
@Service
@RequiredArgsConstructor
public class JournalService {

    public static final Set<String> PARTY_TYPES = Set.of("CUSTOMER", "SUPPLIER", "COURIER");

    private final JournalEntryRepository entries;
    private final JournalLineRepository lines;
    private final AccountRepository accounts;
    private final BranchRepository branches;
    private final PeriodService periods;
    private final SequenceService sequences;
    private final AuditService audit;

    public record PostLine(long accountId, BigDecimal debit, BigDecimal credit, String partyType, Long partyId,
            String memo) {

        public static PostLine debit(long accountId, BigDecimal amount) {
            return new PostLine(accountId, amount, BigDecimal.ZERO, null, null, null);
        }

        public static PostLine credit(long accountId, BigDecimal amount) {
            return new PostLine(accountId, BigDecimal.ZERO, amount, null, null, null);
        }
    }

    public record PostRequest(LocalDate date, long branchId, String sourceType, Long sourceId, String reference,
            String narration, List<PostLine> lines, Long reversalOfId) {

        public PostRequest(LocalDate date, long branchId, String sourceType, Long sourceId, String reference,
                String narration, List<PostLine> lines) {
            this(date, branchId, sourceType, sourceId, reference, narration, lines, null);
        }
    }

    @Transactional
    public JournalEntry post(PostRequest req) {
        if (req.narration() == null || req.narration().isBlank()) {
            throw ApiException.badRequest("NARRATION_REQUIRED", "Write what this entry is for.");
        }
        if (req.lines() == null || req.lines().size() < 2) {
            throw ApiException.badRequest("TOO_FEW_LINES", "An entry needs at least one debit and one credit line.");
        }
        if (!branches.existsById(req.branchId())) {
            throw ApiException.badRequest("BRANCH_NOT_FOUND", "Branch not found.");
        }
        periods.requireOpen(req.date());

        Map<Long, Account> accountMap = accounts.findAllById(req.lines().stream().map(PostLine::accountId).toList())
                .stream().collect(Collectors.toMap(Account::getId, Function.identity()));
        BigDecimal totalDebit = BigDecimal.ZERO;
        BigDecimal totalCredit = BigDecimal.ZERO;
        List<PostLine> clean = new ArrayList<>();
        int n = 0;
        for (PostLine l : req.lines()) {
            n++;
            BigDecimal d = amount(l.debit(), n);
            BigDecimal c = amount(l.credit(), n);
            if ((d.signum() > 0) == (c.signum() > 0)) {
                throw ApiException.badRequest("LINE_ONE_SIDE", "Line " + n + " must have either a debit or a credit.");
            }
            Account a = accountMap.get(l.accountId());
            if (a == null) {
                throw ApiException.badRequest("ACCOUNT_NOT_FOUND", "Line " + n + ": account not found.");
            }
            if (!a.isPostable()) {
                throw ApiException.badRequest("ACCOUNT_NOT_POSTABLE",
                        "Line " + n + ": " + a.getName() + " is a group account; pick an account under it.");
            }
            if (!a.isActive()) {
                throw ApiException.badRequest("ACCOUNT_INACTIVE", "Line " + n + ": " + a.getName() + " is switched off.");
            }
            if ((l.partyType() == null) != (l.partyId() == null)
                    || (l.partyType() != null && !PARTY_TYPES.contains(l.partyType()))) {
                throw ApiException.badRequest("PARTY_INVALID", "Line " + n + ": party is incomplete.");
            }
            totalDebit = totalDebit.add(d);
            totalCredit = totalCredit.add(c);
            clean.add(new PostLine(l.accountId(), d, c, l.partyType(), l.partyId(), blank(l.memo())));
        }
        if (totalDebit.compareTo(totalCredit) != 0) {
            throw ApiException.badRequest("NOT_BALANCED", "Debits (" + totalDebit.toPlainString()
                    + ") and credits (" + totalCredit.toPlainString() + ") must be equal.");
        }

        JournalEntry e = new JournalEntry();
        e.setEntryNo(sequences.next("JOURNAL", null, "JE-"));
        e.setEntryDate(req.date());
        e.setBranchId(req.branchId());
        e.setSourceType(req.sourceType());
        e.setSourceId(req.sourceId());
        e.setReversalOfId(req.reversalOfId());
        e.setReference(blank(req.reference()));
        e.setNarration(req.narration().trim());
        e.setTotal(totalDebit);
        e.setPostedAt(LocalDateTime.now());
        e.setPostedBy(CurrentUserHolder.actor());
        e.setIpAddress(ClientInfo.ip());
        entries.save(e);

        int lineNo = 0;
        for (PostLine l : clean) {
            JournalLine jl = new JournalLine();
            jl.setEntryId(e.getId());
            jl.setLineNo(++lineNo);
            jl.setAccountId(l.accountId());
            jl.setDebit(l.debit());
            jl.setCredit(l.credit());
            jl.setEntryDate(e.getEntryDate());
            jl.setBranchId(e.getBranchId());
            jl.setPartyType(l.partyType());
            jl.setPartyId(l.partyId());
            jl.setMemo(l.memo());
            lines.save(jl);
        }
        return e;
    }

    /** Manual voucher from the Journal screen, posted in the user's working branch. */
    @Transactional
    public JournalEntryDto postVoucher(VoucherRequest req) {
        long branch = CurrentUserHolder.require().branchId();
        JournalEntry e = post(new PostRequest(req.date(), branch, "MANUAL", null, req.reference(), req.narration(),
                req.lines().stream().map(l -> new PostLine(l.accountId(),
                        l.debit() == null ? BigDecimal.ZERO : l.debit(), l.credit() == null ? BigDecimal.ZERO : l.credit(),
                        blank(l.partyType()), l.partyId(), l.memo())).toList()));
        audit.record("journal.voucher-posted", "journal", e.getId(), null,
                Map.of("entryNo", e.getEntryNo(), "total", e.getTotal()));
        return get(e.getId());
    }

    /**
     * Posts the mirror image of an entry (debits become credits) and marks the
     * original REVERSED. A reversal itself can't be reversed: post a new entry instead.
     */
    @Transactional
    public JournalEntryDto reverse(long entryId, String reason, LocalDate date) {
        JournalEntry original = entries.findById(entryId)
                .orElseThrow(() -> ApiException.notFound("ENTRY_NOT_FOUND", "Journal entry not found."));
        if (!"POSTED".equals(original.getStatus())) {
            throw ApiException.conflict("ALREADY_REVERSED", "This entry is already reversed.");
        }
        if (original.getReversalOfId() != null) {
            throw ApiException.conflict("REVERSAL_OF_REVERSAL", "A reversal can't be reversed; post a new entry instead.");
        }
        List<PostLine> mirrored = lines.findByEntryIdOrderByLineNoAsc(entryId).stream()
                .map(l -> new PostLine(l.getAccountId(), l.getCredit(), l.getDebit(), l.getPartyType(), l.getPartyId(),
                        l.getMemo()))
                .toList();
        JournalEntry rev = post(new PostRequest(date == null ? LocalDate.now() : date, original.getBranchId(),
                original.getSourceType(), original.getSourceId(), original.getEntryNo(),
                "Reversal of " + original.getEntryNo() + ": " + reason.trim(), mirrored, original.getId()));
        original.setStatus("REVERSED");
        original.setReversedById(rev.getId());
        audit.record("journal.reversed", "journal", original.getId(), reason,
                Map.of("entryNo", original.getEntryNo(), "reversalNo", rev.getEntryNo()));
        return get(rev.getId());
    }

    @Transactional(readOnly = true)
    public JournalEntryDto get(long id) {
        JournalEntry e = entries.findById(id)
                .orElseThrow(() -> ApiException.notFound("ENTRY_NOT_FOUND", "Journal entry not found."));
        List<JournalLine> ls = lines.findByEntryIdOrderByLineNoAsc(id);
        Map<Long, Account> acc = accounts.findAllById(ls.stream().map(JournalLine::getAccountId).toList()).stream()
                .collect(Collectors.toMap(Account::getId, Function.identity()));
        return JournalEntryDto.of(e, ls.stream().map(l -> {
            Account a = acc.get(l.getAccountId());
            return new JournalEntryDto.Line(l.getLineNo(), l.getAccountId(), a.getCode(), a.getName(), l.getDebit(),
                    l.getCredit(), l.getPartyType(), l.getPartyId(), l.getMemo());
        }).toList());
    }

    @Transactional(readOnly = true)
    public PageResponse<JournalEntryDto> search(LocalDate from, LocalDate to, String sourceType, Long branchId, String q,
            int page, int size) {
        return PageResponse.of(entries.search(from, to, sourceType == null ? "" : sourceType,
                        branchId == null ? 0 : branchId, q == null ? "" : q.trim(),
                        PageRequest.of(Math.max(page, 0), Math.min(Math.max(size, 1), 200))),
                e -> JournalEntryDto.of(e, List.of()));
    }

    private static BigDecimal amount(BigDecimal v, int line) {
        if (v == null) return BigDecimal.ZERO.setScale(2);
        if (v.signum() < 0) {
            throw ApiException.badRequest("NEGATIVE_AMOUNT", "Line " + line + ": amounts can't be negative.");
        }
        try {
            return v.setScale(2, RoundingMode.UNNECESSARY);
        } catch (ArithmeticException e) {
            throw ApiException.badRequest("TOO_MANY_DECIMALS", "Line " + line + ": use at most 2 decimal places.");
        }
    }

    private static String blank(String s) {
        return s == null || s.isBlank() ? null : s.trim();
    }
}
