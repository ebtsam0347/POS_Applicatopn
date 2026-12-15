package com.pos.sales.repository;

import com.pos.sales.entity.ReturnLine;
import java.util.List;
import org.springframework.data.jpa.repository.JpaRepository;

public interface ReturnLineRepository extends JpaRepository<ReturnLine, Long> {

    List<ReturnLine> findByReturnIdOrderByLineNo(long returnId);

    List<ReturnLine> findByInvoiceLineIdIn(List<Long> invoiceLineIds);
}
