package com.pos.party.service;

import com.pos.common.error.ApiException;
import com.pos.common.web.PageResponse;
import com.pos.core.service.AuditService;
import com.pos.party.dto.request.SupplierRequest;
import com.pos.party.dto.response.SupplierDto;
import com.pos.party.entity.Supplier;
import com.pos.party.repository.SupplierRepository;
import java.util.Map;
import java.util.Objects;
import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Sort;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
@RequiredArgsConstructor
public class SupplierService {

    private final SupplierRepository repo;
    private final AuditService audit;

    @Transactional(readOnly = true)
    public PageResponse<SupplierDto> search(String q, boolean activeOnly, int page, int size) {
        return PageResponse.of(repo.search(q == null ? "" : q.trim(), activeOnly,
                PageRequest.of(Math.max(page, 0), Math.min(Math.max(size, 1), 200), Sort.by("name"))), SupplierDto::of);
    }

    @Transactional
    public SupplierDto create(SupplierRequest req) {
        Supplier s = new Supplier();
        apply(s, req);
        repo.save(s);
        audit.record("supplier.created", "supplier", s.getId(), null, Map.of("name", s.getName()));
        return SupplierDto.of(s);
    }

    @Transactional
    public SupplierDto update(long id, SupplierRequest req) {
        Supplier s = repo.findById(id).orElseThrow(() -> ApiException.notFound("SUPPLIER_NOT_FOUND", "Supplier not found."));
        apply(s, req);
        return SupplierDto.of(s);
    }

    private void apply(Supplier s, SupplierRequest req) {
        repo.findByNameIgnoreCase(req.name().trim()).filter(o -> !Objects.equals(o.getId(), s.getId())).ifPresent(o -> {
            throw ApiException.conflict("SUPPLIER_EXISTS", "A supplier with this name already exists.");
        });
        s.setName(req.name().trim());
        s.setContactPerson(blank(req.contactPerson()));
        s.setPhone(Phones.normalize(req.phone()));
        s.setEmail(blank(req.email()));
        s.setAddress(blank(req.address()));
        s.setNtn(blank(req.ntn()));
        s.setPaymentTermsDays(req.paymentTermsDays() == null ? 0 : req.paymentTermsDays());
        s.setNotes(blank(req.notes()));
        if (req.active() != null) s.setActive(req.active());
    }

    private static String blank(String v) {
        return v == null || v.isBlank() ? null : v.trim();
    }
}
