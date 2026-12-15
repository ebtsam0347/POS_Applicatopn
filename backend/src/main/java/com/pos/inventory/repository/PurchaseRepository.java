package com.pos.inventory.repository;

import com.pos.inventory.entity.Purchase;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.JpaSpecificationExecutor;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface PurchaseRepository extends JpaRepository<Purchase, Long>, JpaSpecificationExecutor<Purchase> {

    @Query("select case when count(p) > 0 then true else false end from Purchase p where p.supplierId = :supplierId and lower(p.supplierInvoiceNo) = lower(:invoiceNo)")
    boolean invoiceExists(@Param("supplierId") long supplierId, @Param("invoiceNo") String invoiceNo);
}
