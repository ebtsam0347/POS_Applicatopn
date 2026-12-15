package com.pos.sales.repository;

import com.pos.sales.entity.CashMovement;
import java.util.List;
import org.springframework.data.jpa.repository.JpaRepository;

public interface CashMovementRepository extends JpaRepository<CashMovement, Long> {

    List<CashMovement> findByShiftIdOrderById(long shiftId);
}
