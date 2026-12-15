package com.pos.party.repository;

import com.pos.party.entity.Supplier;
import java.util.Optional;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface SupplierRepository extends JpaRepository<Supplier, Long> {

    @Query("select s from Supplier s where lower(s.name) = lower(:name)")
    Optional<Supplier> findByNameIgnoreCase(@Param("name") String name);

    @Query("""
            select s from Supplier s
            where (:q = '' or lower(s.name) like lower(concat('%', :q, '%')) or s.phone like concat('%', :q, '%'))
              and (:activeOnly = false or s.active = true)
            """)
    Page<Supplier> search(@Param("q") String q, @Param("activeOnly") boolean activeOnly, Pageable pageable);
}
