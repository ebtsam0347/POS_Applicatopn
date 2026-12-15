package com.pos.sales.service;

import static org.assertj.core.api.Assertions.assertThat;

import java.math.BigDecimal;
import org.junit.jupiter.api.Test;

class CheckoutRoundingTest {

    @Test
    void roundsToTheConfiguredStep() {
        assertThat(CheckoutService.roundTo(new BigDecimal("7250.25"), 1)).isEqualByComparingTo("7250");
        assertThat(CheckoutService.roundTo(new BigDecimal("7250.50"), 1)).isEqualByComparingTo("7251");
        assertThat(CheckoutService.roundTo(new BigDecimal("1247.00"), 5)).isEqualByComparingTo("1245");
        assertThat(CheckoutService.roundTo(new BigDecimal("1248.00"), 5)).isEqualByComparingTo("1250");
        assertThat(CheckoutService.roundTo(new BigDecimal("1255.00"), 10)).isEqualByComparingTo("1260");
        assertThat(CheckoutService.roundTo(new BigDecimal("0.00"), 10).scale()).isEqualTo(2);
    }
}
