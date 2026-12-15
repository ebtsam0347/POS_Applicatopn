package com.pos.accounting.dto.response;

import com.pos.accounting.entity.JournalEntry;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.List;

public record JournalEntryDto(long id, String entryNo, LocalDate entryDate, long branchId, String sourceType,
        Long sourceId, String reference, String narration, String status, Long reversalOfId, Long reversedById,
        BigDecimal total, LocalDateTime postedAt, String postedBy, List<Line> lines) {

    public record Line(int lineNo, long accountId, String accountCode, String accountName, BigDecimal debit,
            BigDecimal credit, String partyType, Long partyId, String memo) {}

    public static JournalEntryDto of(JournalEntry e, List<Line> lines) {
        return new JournalEntryDto(e.getId(), e.getEntryNo(), e.getEntryDate(), e.getBranchId(), e.getSourceType(),
                e.getSourceId(), e.getReference(), e.getNarration(), e.getStatus(), e.getReversalOfId(),
                e.getReversedById(), e.getTotal(), e.getPostedAt(), e.getPostedBy(), lines);
    }
}
