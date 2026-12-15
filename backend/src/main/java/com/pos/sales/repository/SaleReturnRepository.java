package com.pos.sales.repository;

import com.pos.sales.entity.SaleReturn;
import java.util.List;
import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;

public interface SaleReturnRepository extends JpaRepository<SaleReturn, Long> {

    Optional<SaleReturn> findByIdempotencyKey(String key);

    List<SaleReturn> findByInvoiceIdOrderById(long invoiceId);
}
