package com.pos.accounting.repository;

import com.pos.accounting.entity.FiscalPeriod;
import java.util.List;
import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;

public interface FiscalPeriodRepository extends JpaRepository<FiscalPeriod, Long> {

    Optional<FiscalPeriod> findByYearAndMonth(int year, int month);

    List<FiscalPeriod> findAllByOrderByYearDescMonthDesc();
}
