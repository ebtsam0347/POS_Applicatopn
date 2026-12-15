package com.pos.inventory.repository;

import com.pos.inventory.entity.PurchaseLine;
import java.util.List;
import org.springframework.data.jpa.repository.JpaRepository;

public interface PurchaseLineRepository extends JpaRepository<PurchaseLine, Long> {

    List<PurchaseLine> findByPurchaseIdOrderByLineNoAsc(long purchaseId);
}
