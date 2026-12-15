package com.pos.inventory.repository;

import com.pos.inventory.entity.AdjustmentLine;
import java.util.List;
import org.springframework.data.jpa.repository.JpaRepository;

public interface AdjustmentLineRepository extends JpaRepository<AdjustmentLine, Long> {

    List<AdjustmentLine> findByAdjustmentIdOrderByLineNoAsc(long adjustmentId);
}
