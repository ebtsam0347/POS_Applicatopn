package com.pos.party.service;

import com.pos.common.error.ApiException;
import com.pos.common.money.Money;
import com.pos.common.web.PageResponse;
import com.pos.core.service.AuditService;
import com.pos.party.dto.request.CustomerRequest;
import com.pos.party.dto.response.CustomerDto;
import com.pos.party.entity.Customer;
import com.pos.party.repository.CustomerRepository;
import java.math.BigDecimal;
import java.util.Map;
import java.util.Objects;
import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Sort;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
@RequiredArgsConstructor
public class CustomerService {

    private final CustomerRepository repo;
    private final AuditService audit;

    @Transactional(readOnly = true)
    public PageResponse<CustomerDto> search(String q, boolean activeOnly, int page, int size) {
        String term = q == null ? "" : q.trim();
        if (term.matches("[+\\d\\s-]{4,}")) {
            term = term.replaceAll("\\D", "");
        }
        return PageResponse.of(repo.search(term, activeOnly,
                PageRequest.of(Math.max(page, 0), Math.min(Math.max(size, 1), 200), Sort.by("name"))), CustomerDto::of);
    }

    @Transactional(readOnly = true)
    public CustomerDto byPhone(String phone) {
        return repo.findByPhone(Phones.normalize(phone)).map(CustomerDto::of)
                .orElseThrow(() -> ApiException.notFound("CUSTOMER_NOT_FOUND", "No customer with this phone number."));
    }

    @Transactional
    public CustomerDto create(CustomerRequest req) {
        Customer c = new Customer();
        apply(c, req);
        repo.save(c);
        audit.record("customer.created", "customer", c.getId(), null, Map.of("name", c.getName()));
        return CustomerDto.of(c);
    }

    @Transactional
    public CustomerDto update(long id, CustomerRequest req) {
        Customer c = repo.findById(id).orElseThrow(() -> ApiException.notFound("CUSTOMER_NOT_FOUND", "Customer not found."));
        BigDecimal oldLimit = c.getCreditLimit();
        apply(c, req);
        if (oldLimit.compareTo(c.getCreditLimit()) != 0) {
            audit.record("customer.credit-limit", "customer", c.getId(), null,
                    Map.of("from", oldLimit, "to", c.getCreditLimit()));
        }
        return CustomerDto.of(c);
    }

    private void apply(Customer c, CustomerRequest req) {
        String phone = Phones.normalize(req.phone());
        if (phone != null) {
            repo.findByPhone(phone).filter(o -> !Objects.equals(o.getId(), c.getId())).ifPresent(o -> {
                throw ApiException.conflict("PHONE_TAKEN", "Customer " + o.getName() + " already has this phone number.");
            });
        }
        c.setName(req.name().trim());
        c.setPhone(phone);
        c.setEmail(blank(req.email()));
        c.setAddress(blank(req.address()));
        c.setCreditLimit(req.creditLimit() == null ? Money.ZERO : Money.of(req.creditLimit()));
        c.setNotes(blank(req.notes()));
        if (req.active() != null) c.setActive(req.active());
    }

    private static String blank(String s) {
        return s == null || s.isBlank() ? null : s.trim();
    }
}
