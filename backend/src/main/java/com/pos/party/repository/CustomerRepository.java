package com.pos.party.repository;

import com.pos.party.entity.Customer;
import java.util.Optional;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface CustomerRepository extends JpaRepository<Customer, Long> {

    Optional<Customer> findByPhone(String phone);

    @Query("""
            select c from Customer c
            where (:q = '' or lower(c.name) like lower(concat('%', :q, '%')) or c.phone like concat('%', :q, '%'))
              and (:activeOnly = false or c.active = true)
            """)
    Page<Customer> search(@Param("q") String q, @Param("activeOnly") boolean activeOnly, Pageable pageable);
}
