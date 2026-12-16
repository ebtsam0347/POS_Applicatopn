package com.pos.online.service;

import lombok.RequiredArgsConstructor;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

/** Timers for the Shopify sync. Each does nothing until the sync is switched on. */
@Component
@RequiredArgsConstructor
@ConditionalOnProperty(name = "pos.online.scheduler-enabled", havingValue = "true", matchIfMissing = true)
public class OnlineSyncJobs {

    private final OnlineSyncService sync;

    @Scheduled(initialDelay = 45_000, fixedDelay = 60_000)
    public void stock() {
        if (sync.enabled()) sync.pushStock(false);
    }

    @Scheduled(initialDelay = 30_000, fixedDelay = 120_000)
    public void orders() {
        if (sync.enabled()) sync.pullOrders();
    }

    /** Full re-send at night, in case anything was changed by hand in Shopify. */
    @Scheduled(cron = "0 40 3 * * *")
    public void nightly() {
        if (sync.enabled()) sync.pushStock(true);
    }
}
