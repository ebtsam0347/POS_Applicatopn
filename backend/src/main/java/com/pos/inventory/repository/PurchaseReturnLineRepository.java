package com.pos.inventory.repository;

import com.pos.inventory.entity.PurchaseReturnLine;
import java.util.List;
import org.springframework.data.jpa.repository.JpaRepository;

public interface PurchaseReturnLineRepository extends JpaRepository<PurchaseReturnLine, Long> {

    List<PurchaseReturnLine> findByReturnIdOrderByLineNoAsc(long returnId);
}
