package com.pos.sales.repository;

import com.pos.sales.entity.InvoicePayment;
import java.util.List;
import org.springframework.data.jpa.repository.JpaRepository;

public interface InvoicePaymentRepository extends JpaRepository<InvoicePayment, Long> {

    List<InvoicePayment> findByInvoiceIdOrderByLineNo(long invoiceId);
}
