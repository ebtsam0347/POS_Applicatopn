package com.pos.accounting.repository;

import com.pos.accounting.entity.PaymentMethod;
import java.util.List;
import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;

public interface PaymentMethodRepository extends JpaRepository<PaymentMethod, Long> {

    List<PaymentMethod> findAllByOrderBySortOrderAsc();

    Optional<PaymentMethod> findByCode(String code);
}
