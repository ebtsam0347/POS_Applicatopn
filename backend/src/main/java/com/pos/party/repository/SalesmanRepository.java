package com.pos.party.repository;

import com.pos.party.entity.Salesman;
import java.util.List;
import org.springframework.data.jpa.repository.JpaRepository;

public interface SalesmanRepository extends JpaRepository<Salesman, Long> {

    List<Salesman> findAllByOrderByNameAsc();

    List<Salesman> findByBranchIdOrderByNameAsc(long branchId);
}
