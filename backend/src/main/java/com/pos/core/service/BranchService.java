package com.pos.core.service;

import com.pos.common.error.ApiException;
import com.pos.core.dto.request.BranchRequest;
import com.pos.core.dto.response.BranchDto;
import com.pos.core.entity.Branch;
import com.pos.core.repository.BranchRepository;
import java.util.List;
import java.util.Map;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
@RequiredArgsConstructor
public class BranchService {

    private final BranchRepository repo;
    private final AuditService audit;

    @Transactional(readOnly = true)
    public List<BranchDto> list(boolean includeInactive) {
        return (includeInactive ? repo.findAllByOrderByNameAsc() : repo.findByActiveTrueOrderByNameAsc())
                .stream().map(BranchDto::of).toList();
    }

    @Transactional(readOnly = true)
    public Branch require(long id) {
        return repo.findById(id).orElseThrow(() -> ApiException.notFound("BRANCH_NOT_FOUND", "Branch not found."));
    }

    @Transactional
    public BranchDto create(BranchRequest req) {
        if (req.code() == null) {
            throw ApiException.badRequest("BRANCH_CODE_REQUIRED", "A branch code is required.");
        }
        if (repo.existsByCode(req.code())) {
            throw ApiException.conflict("BRANCH_CODE_TAKEN", "Another branch already uses this code.");
        }
        Branch b = new Branch();
        b.setCode(req.code());
        apply(b, req);
        repo.save(b);
        audit.record("branch.created", "branch", b.getId(), null, Map.of("code", b.getCode(), "name", b.getName()));
        return BranchDto.of(b);
    }

    @Transactional
    public BranchDto update(long id, BranchRequest req) {
        Branch b = require(id);
        if (req.code() != null && !req.code().equals(b.getCode())) {
            throw ApiException.badRequest("BRANCH_CODE_FIXED", "A branch code can't be changed.");
        }
        boolean wasActive = b.isActive();
        apply(b, req);
        if (wasActive && !b.isActive() && repo.findByActiveTrueOrderByNameAsc().size() <= 1) {
            throw ApiException.conflict("LAST_ACTIVE_BRANCH", "At least one branch must stay active.");
        }
        audit.record("branch.updated", "branch", b.getId(), null, Map.of("name", b.getName(), "active", b.isActive()));
        return BranchDto.of(b);
    }

    private static void apply(Branch b, BranchRequest req) {
        b.setName(req.name().trim());
        b.setAddress(req.address());
        b.setPhone(req.phone());
        if (req.active() != null) {
            b.setActive(req.active());
        }
    }
}
