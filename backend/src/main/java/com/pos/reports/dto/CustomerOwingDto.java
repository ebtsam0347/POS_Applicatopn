package com.pos.reports.dto;

import java.math.BigDecimal;
import java.time.LocalDate;

public record CustomerOwingDto(long customerId, String name, String phone, BigDecimal owes, BigDecimal creditLimit,
        LocalDate lastBill, LocalDate lastPayment) {}
