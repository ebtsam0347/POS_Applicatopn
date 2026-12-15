package com.pos.sales.repository;

import com.pos.sales.entity.CustomerReceipt;
import org.springframework.data.jpa.repository.JpaRepository;

public interface CustomerReceiptRepository extends JpaRepository<CustomerReceipt, Long> {}
