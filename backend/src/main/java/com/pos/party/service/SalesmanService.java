package com.pos.party.service;

import com.pos.common.error.ApiException;
import com.pos.core.repository.BranchRepository;
import com.pos.core.service.AuditService;
import com.pos.party.dto.request.SalesmanRequest;
import com.pos.party.dto.response.SalesmanDto;
import com.pos.party.entity.Salesman;
import com.pos.party.repository.SalesmanRepository;
import java.math.RoundingMode;
import java.util.List;
import java.util.Map;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
@RequiredArgsConstructor
public class SalesmanService {

    private final SalesmanRepository repo;
    private final BranchRepository branches;
    private final AuditService audit;

    @Transactional(readOnly = true)
    public List<SalesmanDto> list(Long branchId) {
        return (branchId == null ? repo.findAllByOrderByNameAsc() : repo.findByBranchIdOrderByNameAsc(branchId))
                .stream().map(SalesmanDto::of).toList();
    }

    @Transactional
    public SalesmanDto create(SalesmanRequest req) {
        Salesman s = new Salesman();
        apply(s, req);
        repo.save(s);
        audit.record("salesman.created", "salesman", s.getId(), null,
                Map.of("name", s.getName(), "commission", s.getCommissionPercent()));
        return SalesmanDto.of(s);
    }

    @Transactional
    public SalesmanDto update(long id, SalesmanRequest req) {
        Salesman s = repo.findById(id).orElseThrow(() -> ApiException.notFound("SALESMAN_NOT_FOUND", "Salesman not found."));
        var oldCommission = s.getCommissionPercent();
        apply(s, req);
        if (oldCommission.compareTo(s.getCommissionPercent()) != 0) {
            audit.record("salesman.commission-changed", "salesman", s.getId(), null,
                    Map.of("from", oldCommission, "to", s.getCommissionPercent()));
        }
        return SalesmanDto.of(s);
    }

    private void apply(Salesman s, SalesmanRequest req) {
        if (!branches.existsById(req.branchId())) {
            throw ApiException.badRequest("BRANCH_NOT_FOUND", "Branch not found.");
        }
        s.setName(req.name().trim());
        s.setPhone(Phones.normalize(req.phone()));
        s.setBranchId(req.branchId());
        s.setCommissionPercent(req.commissionPercent().setScale(2, RoundingMode.HALF_UP));
        if (req.active() != null) s.setActive(req.active());
    }
}
