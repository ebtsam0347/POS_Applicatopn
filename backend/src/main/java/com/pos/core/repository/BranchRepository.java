package com.pos.core.repository;

import com.pos.core.entity.Branch;
import java.util.List;
import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;

public interface BranchRepository extends JpaRepository<Branch, Long> {

    List<Branch> findAllByOrderByNameAsc();

    List<Branch> findByActiveTrueOrderByNameAsc();

    Optional<Branch> findByCode(String code);

    boolean existsByCode(String code);
}
