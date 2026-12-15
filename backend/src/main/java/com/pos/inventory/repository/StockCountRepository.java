package com.pos.inventory.repository;

import com.pos.inventory.entity.StockCount;
import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.JpaSpecificationExecutor;

public interface StockCountRepository extends JpaRepository<StockCount, Long>, JpaSpecificationExecutor<StockCount> {

    Optional<StockCount> findByBranchIdAndStatus(long branchId, String status);
}
