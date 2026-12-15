package com.pos.core.service;

import com.pos.core.entity.DocumentSequence;
import com.pos.core.repository.BranchRepository;
import com.pos.core.repository.DocumentSequenceRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

/**
 * Unbroken document numbers (JE-000001, MAIN-000123). The sequence row is
 * locked until the caller's transaction ends, so a rolled-back document gives
 * its number back and two tills never share one.
 */
@Service
@RequiredArgsConstructor
public class SequenceService {

    private final DocumentSequenceRepository repo;
    private final BranchRepository branches;

    /** Per-branch series, e.g. MAIN-GRN-000001. */
    @Transactional(propagation = Propagation.MANDATORY)
    public String nextForBranch(String docType, long branchId, String shortCode) {
        String code = branches.findById(branchId).map(b -> b.getCode()).orElse("BR" + branchId);
        return next(docType, branchId, code + "-" + shortCode + "-");
    }

    /** @param branchId null for one company-wide series */
    @Transactional(propagation = Propagation.MANDATORY)
    public String next(String docType, Long branchId, String prefixIfNew) {
        DocumentSequence s = repo.lockFor(docType, branchId == null ? 0 : branchId).orElseGet(() -> {
            DocumentSequence n = new DocumentSequence();
            n.setDocType(docType);
            n.setBranchId(branchId);
            n.setPrefix(prefixIfNew);
            n.setNextNumber(1);
            return repo.saveAndFlush(n);
        });
        long number = s.getNextNumber();
        s.setNextNumber(number + 1);
        return s.getPrefix() + String.format("%06d", number);
    }
}
