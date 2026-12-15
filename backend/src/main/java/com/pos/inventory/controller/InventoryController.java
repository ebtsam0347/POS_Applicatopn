package com.pos.inventory.controller;

import com.pos.common.security.RequirePermission;
import com.pos.common.web.PageResponse;
import com.pos.inventory.dto.request.AdjustmentRequest;
import com.pos.inventory.dto.request.CountScanRequest;
import com.pos.inventory.dto.request.PurchaseRequest;
import com.pos.inventory.dto.request.PurchaseReturnRequest;
import com.pos.inventory.dto.request.SupplierPaymentRequest;
import com.pos.inventory.dto.response.CountDto;
import com.pos.inventory.dto.response.MovementDto;
import com.pos.inventory.dto.response.StockDocDto;
import com.pos.inventory.dto.response.StockRowDto;
import com.pos.inventory.dto.response.SupplierBalanceDto;
import com.pos.inventory.service.AdjustmentService;
import com.pos.inventory.service.InventoryQueryService;
import com.pos.inventory.service.PurchaseService;
import com.pos.inventory.service.StockCountService;
import com.pos.inventory.service.SupplierPaymentService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;
import java.util.Map;
import lombok.RequiredArgsConstructor;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

@Tag(name = "Inventory")
@RestController
@RequiredArgsConstructor
public class InventoryController {

    private final InventoryQueryService query;
    private final PurchaseService purchases;
    private final AdjustmentService adjustments;
    private final StockCountService counts;
    private final SupplierPaymentService payments;

    // ------------------------------------------------------------ stock

    @Operation(summary = "Stock per item in a branch (default: your branch)")
    @GetMapping("/inventory/stock")
    @RequirePermission("inventory.stock.read")
    public PageResponse<StockRowDto> stock(@RequestParam(required = false) Long branchId,
            @RequestParam(required = false) String q, @RequestParam(defaultValue = "false") boolean lowOnly,
            @RequestParam(defaultValue = "false") boolean inStockOnly,
            @RequestParam(defaultValue = "0") int page, @RequestParam(defaultValue = "100") int size) {
        return query.stock(branchId, q, lowOnly, inStockOnly, page, size);
    }

    @Operation(summary = "Total stock value at average cost")
    @GetMapping("/inventory/stock/value")
    @RequirePermission("inventory.stock.read")
    public Map<String, BigDecimal> value(@RequestParam(required = false) Long branchId) {
        return Map.of("value", query.stockValue(branchId));
    }

    @Operation(summary = "Last 200 stock movements of one item")
    @GetMapping("/inventory/stock/{variantId}/movements")
    @RequirePermission("inventory.stock.read")
    public List<MovementDto> movements(@PathVariable long variantId, @RequestParam(required = false) Long branchId) {
        return query.movements(variantId, branchId);
    }

    // ------------------------------------------------------------ documents

    @Operation(summary = "List purchases, returns, adjustments or supplier payments")
    @GetMapping("/inventory/documents/{kind}")
    @RequirePermission({"inventory.purchases.read", "inventory.adjustments.write", "accounting.payments.write"})
    public PageResponse<StockDocDto> documents(@PathVariable String kind,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate from,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate to,
            @RequestParam(required = false) Long supplierId, @RequestParam(required = false) Long branchId,
            @RequestParam(defaultValue = "0") int page, @RequestParam(defaultValue = "50") int size) {
        LocalDate end = to == null ? LocalDate.now() : to;
        return query.documents(kind.toUpperCase(), from == null ? end.minusDays(30) : from, end, supplierId, branchId, page, size);
    }

    @Operation(summary = "Receive goods from a supplier (GRN)")
    @PostMapping("/inventory/purchases")
    @ResponseStatus(HttpStatus.CREATED)
    @RequirePermission("inventory.purchases.write")
    public StockDocDto receive(@Valid @RequestBody PurchaseRequest req) {
        return purchases.receive(req);
    }

    @Operation(summary = "One purchase with its lines")
    @GetMapping("/inventory/purchases/{id}")
    @RequirePermission("inventory.purchases.read")
    public StockDocDto purchase(@PathVariable long id) {
        return purchases.getPurchase(id);
    }

    @Operation(summary = "Return goods to a supplier")
    @PostMapping("/inventory/purchase-returns")
    @ResponseStatus(HttpStatus.CREATED)
    @RequirePermission("inventory.purchases.write")
    public StockDocDto returnGoods(@Valid @RequestBody PurchaseReturnRequest req) {
        return purchases.returnToSupplier(req);
    }

    @Operation(summary = "One purchase return with its lines")
    @GetMapping("/inventory/purchase-returns/{id}")
    @RequirePermission("inventory.purchases.read")
    public StockDocDto purchaseReturn(@PathVariable long id) {
        return purchases.getReturn(id);
    }

    @Operation(summary = "Opening stock, damage or correction")
    @PostMapping("/inventory/adjustments")
    @ResponseStatus(HttpStatus.CREATED)
    @RequirePermission("inventory.adjustments.write")
    public StockDocDto adjust(@Valid @RequestBody AdjustmentRequest req) {
        return adjustments.create(req);
    }

    @Operation(summary = "One adjustment with its lines")
    @GetMapping("/inventory/adjustments/{id}")
    @RequirePermission({"inventory.adjustments.write", "inventory.stock.read"})
    public StockDocDto adjustment(@PathVariable long id) {
        return adjustments.get(id);
    }

    // ------------------------------------------------------------ counts

    @Operation(summary = "Recent stock counts of your branch")
    @GetMapping("/inventory/counts")
    @RequirePermission({"inventory.adjustments.write", "inventory.counts.approve"})
    public List<CountDto> counts() {
        return counts.recent();
    }

    @Operation(summary = "Start a stock count in your branch")
    @PostMapping("/inventory/counts")
    @ResponseStatus(HttpStatus.CREATED)
    @RequirePermission("inventory.adjustments.write")
    public CountDto startCount(@RequestParam(required = false) Long categoryId, @RequestParam(required = false) String notes) {
        return counts.start(categoryId, notes);
    }

    @Operation(summary = "A count with counted vs system quantities")
    @GetMapping("/inventory/counts/{id}")
    @RequirePermission({"inventory.adjustments.write", "inventory.counts.approve"})
    public CountDto count(@PathVariable long id) {
        return counts.get(id);
    }

    @Operation(summary = "Scan a barcode (adds 1) or set an item's counted quantity")
    @PostMapping("/inventory/counts/{id}/scan")
    @RequirePermission("inventory.adjustments.write")
    public CountDto scan(@PathVariable long id, @Valid @RequestBody CountScanRequest req) {
        return counts.scan(id, req);
    }

    @Operation(summary = "Approve: book the differences as a stock adjustment")
    @PostMapping("/inventory/counts/{id}/approve")
    @RequirePermission("inventory.counts.approve")
    public CountDto approve(@PathVariable long id) {
        return counts.approve(id);
    }

    @Operation(summary = "Cancel an open count")
    @PostMapping("/inventory/counts/{id}/cancel")
    @RequirePermission("inventory.adjustments.write")
    public CountDto cancel(@PathVariable long id) {
        return counts.cancel(id);
    }

    // ------------------------------------------------------------ suppliers' money

    @Operation(summary = "Pay a supplier")
    @PostMapping("/inventory/supplier-payments")
    @ResponseStatus(HttpStatus.CREATED)
    @RequirePermission("accounting.payments.write")
    public StockDocDto pay(@Valid @RequestBody SupplierPaymentRequest req) {
        return payments.pay(req);
    }

    @Operation(summary = "What we owe each supplier")
    @GetMapping("/suppliers/balances")
    @RequirePermission("party.suppliers.read")
    public List<SupplierBalanceDto> balances(@RequestParam(defaultValue = "false") boolean nonZeroOnly) {
        return query.supplierBalances(nonZeroOnly);
    }

    @Operation(summary = "Supplier statement with running balance")
    @GetMapping("/suppliers/{id}/statement")
    @RequirePermission("party.suppliers.read")
    public InventoryQueryService.Statement statement(@PathVariable long id,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate from,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate to) {
        LocalDate end = to == null ? LocalDate.now() : to;
        return query.supplierStatement(id, from == null ? end.minusMonths(3) : from, end);
    }
}
