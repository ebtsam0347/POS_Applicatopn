package com.pos.online.controller;

import com.pos.common.error.ApiException;
import com.pos.core.service.SettingsService;
import com.pos.online.dto.OnlineDtos.OrderDetail;
import com.pos.online.dto.OnlineDtos.OrdersPage;
import com.pos.online.dto.OnlineDtos.SyncSettings;
import com.pos.online.dto.OnlineDtos.SyncStatus;
import com.pos.online.dto.SettlementDtos.OutstandingList;
import com.pos.online.dto.SettlementDtos.SettleRequest;
import com.pos.online.dto.SettlementDtos.Settlement;
import com.pos.online.service.OnlineQueryService;
import com.pos.online.service.SettlementService;
import jakarta.validation.Valid;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.ResponseStatus;
import com.pos.online.service.OnlineSyncService;
import com.pos.online.service.OnlineSyncService.RunResult;
import com.pos.online.shopify.ShopifyGateway;
import com.pos.common.security.RequirePermission;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

@Tag(name = "Online store (Shopify)")
@RestController
@RequestMapping("/online")
@RequiredArgsConstructor
public class OnlineController {

    private final OnlineQueryService query;
    private final OnlineSyncService sync;
    private final ShopifyGateway shopify;
    private final SettingsService settings;
    private final SettlementService settlements;

    @Operation(summary = "Delivered orders the courier (COD) or gateway (GATEWAY) has not paid for yet")
    @GetMapping("/settlements/outstanding")
    @RequirePermission("online.orders.read")
    public OutstandingList outstanding(@RequestParam(defaultValue = "COD") String kind) {
        return settlements.outstanding(kind);
    }

    @Operation(summary = "Past courier remittances and gateway payouts")
    @GetMapping("/settlements")
    @RequirePermission("online.orders.read")
    public List<Settlement> settlementList(@RequestParam(required = false) String kind) {
        return settlements.list(kind, null);
    }

    @Operation(summary = "Record money received for delivered orders, less the courier's or gateway's charges")
    @PostMapping("/settlements")
    @ResponseStatus(HttpStatus.CREATED)
    @RequirePermission("online.orders.write")
    public Settlement settle(@Valid @RequestBody SettleRequest req) {
        return settlements.settle(req);
    }

    @Operation(summary = "Online orders, newest first; status OPEN, FULFILLED, CANCELLED, RETURNED or ATTENTION")
    @GetMapping("/orders")
    @RequirePermission("online.orders.read")
    public OrdersPage orders(@RequestParam(required = false) String status, @RequestParam(required = false) String q,
            @RequestParam(defaultValue = "0") int page, @RequestParam(defaultValue = "25") int size) {
        return query.orders(status, q, page, size);
    }

    @Operation(summary = "One online order with its lines")
    @GetMapping("/orders/{id}")
    @RequirePermission("online.orders.read")
    public OrderDetail order(@PathVariable long id) {
        return query.order(id);
    }

    @Operation(summary = "Connection, settings and recent runs of the sync")
    @GetMapping("/sync")
    @RequirePermission("online.sync.manage")
    public SyncStatus status() {
        return query.status();
    }

    @Operation(summary = "Shopify locations to choose where stock goes")
    @GetMapping("/sync/locations")
    @RequirePermission("online.sync.manage")
    public List<ShopifyGateway.Location> locations() {
        return shopify.locations();
    }

    @Operation(summary = "Switch the sync on or off, choose the location and the branch whose stock is sold online")
    @PutMapping("/sync/settings")
    @RequirePermission("online.sync.manage")
    public SyncStatus saveSettings(@RequestBody SyncSettings s) {
        if (s.enabled() && (s.locationId() == null || s.locationId().isBlank())) {
            throw ApiException.badRequest("NO_LOCATION", "Choose the Shopify location before switching the sync on.");
        }
        if (s.enabled() && !shopify.configured()) {
            throw ApiException.unprocessable("SHOPIFY_NOT_CONFIGURED",
                    "Shopify isn't connected. Put POS_SHOPIFY_SHOP_DOMAIN and POS_SHOPIFY_ACCESS_TOKEN in .env and restart.");
        }
        Map<String, String> changes = new LinkedHashMap<>();
        changes.put("online.sync-enabled", String.valueOf(s.enabled()));
        changes.put("online.location-id", s.locationId() == null ? "" : s.locationId().trim());
        if (s.branchId() != null) changes.put("online.branch-id", String.valueOf(s.branchId()));
        settings.update(changes);
        return query.status();
    }

    @Operation(summary = "Send stock to Shopify now (all=true re-sends every item)")
    @PostMapping("/sync/stock")
    @RequirePermission("online.sync.manage")
    public RunResult pushStock(@RequestParam(defaultValue = "false") boolean all) {
        requireEnabled();
        return sync.pushStock(all);
    }

    @Operation(summary = "Read new and changed orders from Shopify now")
    @PostMapping("/sync/orders")
    @RequirePermission("online.sync.manage")
    public RunResult pullOrders() {
        requireEnabled();
        return sync.pullOrders();
    }

    private void requireEnabled() {
        if (!sync.enabled()) {
            throw ApiException.unprocessable("SYNC_OFF", "Switch the Shopify sync on first.");
        }
    }
}
