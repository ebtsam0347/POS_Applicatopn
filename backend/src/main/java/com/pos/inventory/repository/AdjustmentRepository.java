package com.pos.inventory.repository;

import com.pos.inventory.entity.Adjustment;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.JpaSpecificationExecutor;

public interface AdjustmentRepository extends JpaRepository<Adjustment, Long>, JpaSpecificationExecutor<Adjustment> {}
