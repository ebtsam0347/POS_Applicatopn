package com.pos.sales.controller;

import com.pos.common.security.RequirePermission;
import com.pos.common.web.PageResponse;
import com.pos.sales.dto.request.CashMovementRequest;
import com.pos.sales.dto.request.CheckoutRequest;
import com.pos.sales.dto.request.CloseShiftRequest;
import com.pos.sales.dto.request.CustomerReceiptRequest;
import com.pos.sales.dto.request.OpenShiftRequest;
import com.pos.sales.dto.request.ReturnRequest;
import com.pos.sales.dto.request.VoidRequest;
import com.pos.sales.dto.response.CreditNoteDto;
import com.pos.sales.dto.response.CustomerReceiptDto;
import com.pos.sales.dto.response.ReturnDto;
import com.pos.sales.dto.response.CashMovementDto;
import com.pos.sales.dto.response.InvoiceDto;
import com.pos.sales.dto.response.InvoiceSummaryDto;
import com.pos.sales.dto.response.ShiftDto;
import com.pos.sales.dto.response.ShiftSummaryDto;
import com.pos.sales.dto.response.TillDto;
import com.pos.sales.service.LoyaltyService;
import com.pos.sales.service.CheckoutService;
import com.pos.sales.service.CustomerAccountService;
import com.pos.sales.service.ReturnService;
import com.pos.sales.service.SalesQueryService;
import com.pos.sales.service.ShiftService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import java.time.LocalDate;
import java.util.List;
import lombok.RequiredArgsConstructor;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

@Tag(name = "Sales")
@RestController
@RequiredArgsConstructor
public class SalesController {

    private final ShiftService shifts;
    private final CheckoutService checkout;
    private final SalesQueryService query;
    private final ReturnService returns;
    private final CustomerAccountService accounts;
    private final LoyaltyService loyalty;

    // ------------------------------------------------------------ till

    @Operation(summary = "What the till screen needs: your open shift, payment methods, salesmen, discount limit")
    @GetMapping("/sales/till")
    @RequirePermission("sales.invoices.write")
    public TillDto till() {
        return query.till();
    }

    @Operation(summary = "Save a bill. Same idempotency key again returns the bill already saved.")
    @PostMapping("/sales/invoices")
    @ResponseStatus(HttpStatus.CREATED)
    @RequirePermission("sales.invoices.write")
    public InvoiceDto checkout(@Valid @RequestBody CheckoutRequest req) {
        return checkout.checkout(req);
    }

    @Operation(summary = "Bills of your branch, newest first")
    @GetMapping("/sales/invoices")
    @RequirePermission("sales.invoices.read")
    public PageResponse<InvoiceSummaryDto> invoices(
            @RequestParam @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate from,
            @RequestParam @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate to,
            @RequestParam(required = false) String q, @RequestParam(required = false) Long shiftId,
            @RequestParam(defaultValue = "0") int page, @RequestParam(defaultValue = "50") int size) {
        return query.search(from, to, q, shiftId, page, size);
    }

    @Operation(summary = "One bill with lines, payments and the shop details for the receipt")
    @GetMapping("/sales/invoices/{id}")
    @RequirePermission("sales.invoices.read")
    public InvoiceDto invoice(@PathVariable long id) {
        return query.invoice(id);
    }

    @Operation(summary = "Void a whole bill while its shift is open (sales.invoices.void or a manager's approval token)")
    @PostMapping("/sales/invoices/{id}/void")
    @RequirePermission("sales.invoices.write")
    public InvoiceDto voidInvoice(@PathVariable long id, @Valid @RequestBody VoidRequest req) {
        return returns.voidInvoice(id, req);
    }

    // ------------------------------------------------------------ returns, credit notes, customer payments

    @Operation(summary = "Take back pieces of a bill: refund in cash, as a credit note or off the customer's account")
    @PostMapping("/sales/returns")
    @ResponseStatus(HttpStatus.CREATED)
    @RequirePermission("sales.invoices.write")
    public ReturnDto returnItems(@Valid @RequestBody ReturnRequest req) {
        return returns.returnItems(req);
    }

    @Operation(summary = "One return, for the return slip")
    @GetMapping("/sales/returns/{id}")
    @RequirePermission("sales.invoices.read")
    public ReturnDto returnSlip(@PathVariable long id) {
        return returns.returnDto(id);
    }

    @Operation(summary = "A store credit note and what is left on it")
    @GetMapping("/sales/credit-notes/{noteNo}")
    @RequirePermission("sales.invoices.write")
    public CreditNoteDto creditNote(@PathVariable String noteNo) {
        return accounts.creditNote(noteNo);
    }

    @Operation(summary = "Every active item with its price, for the till to keep and use when it can't reach the server")
    @GetMapping("/sales/till/catalog")
    @RequirePermission("sales.invoices.write")
    public java.util.List<com.pos.catalog.dto.response.VariantLookupDto> tillCatalog() {
        return query.tillCatalog();
    }

    @Operation(summary = "Best sellers of my branch (30 days) for the till's quick picks")
    @GetMapping("/sales/till/quick-items")
    @RequirePermission("sales.invoices.write")
    public java.util.List<SalesQueryService.QuickItem> quickItems(
            @org.springframework.web.bind.annotation.RequestParam(required = false) Long category) {
        return query.quickItems(category);
    }

    @Operation(summary = "Categories with stock at my branch, for the till's tabs")
    @GetMapping("/sales/till/categories")
    @RequirePermission("sales.invoices.write")
    public java.util.List<SalesQueryService.TillCategory> tillCategories() {
        return query.tillCategories();
    }

    @Operation(summary = "Every size and colour of a product with my branch's stock")
    @GetMapping("/sales/till/products/{productId}/variants")
    @RequirePermission("sales.invoices.write")
    public java.util.List<SalesQueryService.QuickItem> productVariants(
            @org.springframework.web.bind.annotation.PathVariable long productId) {
        return query.productVariants(productId);
    }

    @Operation(summary = "A customer's loyalty points and their history")
    @GetMapping("/sales/customers/{id}/loyalty")
    @RequirePermission("party.customers.read")
    public LoyaltyService.Account loyalty(@PathVariable long id) {
        return loyalty.account(id);
    }

    public record AdjustPoints(int points, @jakarta.validation.constraints.NotBlank
            @jakarta.validation.constraints.Size(max = 200) String note) {}

    @Operation(summary = "Add or take off points by hand (a manager)")
    @PostMapping("/sales/customers/{id}/loyalty")
    @RequirePermission("sales.discounts.override")
    public LoyaltyService.Account adjustPoints(@PathVariable long id, @jakarta.validation.Valid @RequestBody AdjustPoints req) {
        return loyalty.adjust(id, req.points(), req.note().trim());
    }

    @Operation(summary = "What a customer owes on account")
    @GetMapping("/sales/customers/{id}/balance")
    @RequirePermission("sales.invoices.write")
    public CustomerAccountService.Balance customerBalance(@PathVariable long id) {
        return accounts.balance(id);
    }

    @Operation(summary = "A customer pays towards what they owe")
    @PostMapping("/sales/customer-receipts")
    @ResponseStatus(HttpStatus.CREATED)
    @RequirePermission("sales.receipts.write")
    public CustomerReceiptDto receive(@Valid @RequestBody CustomerReceiptRequest req) {
        return accounts.receive(req);
    }

    // ------------------------------------------------------------ shifts

    @Operation(summary = "Your open shift, or 204 when you have none")
    @GetMapping("/sales/shifts/current")
    @RequirePermission("sales.shifts.write")
    public ResponseEntity<ShiftDto> current() {
        return shifts.current().map(ResponseEntity::ok).orElseGet(() -> ResponseEntity.noContent().build());
    }

    @Operation(summary = "Open a shift with the float in the drawer")
    @PostMapping("/sales/shifts")
    @ResponseStatus(HttpStatus.CREATED)
    @RequirePermission("sales.shifts.write")
    public ShiftDto open(@Valid @RequestBody OpenShiftRequest req) {
        return shifts.open(req);
    }

    @Operation(summary = "Recent shifts of your branch (others' only with sales.shifts.view-all)")
    @GetMapping("/sales/shifts")
    @RequirePermission("sales.shifts.write")
    public List<ShiftDto> recent(@RequestParam(defaultValue = "50") int limit) {
        return shifts.recent(limit);
    }

    @Operation(summary = "Shift totals so far (X report) and the cash expected in the drawer")
    @GetMapping("/sales/shifts/{id}/summary")
    @RequirePermission("sales.shifts.write")
    public ShiftSummaryDto summary(@PathVariable long id) {
        return shifts.summary(id);
    }

    @Operation(summary = "Close a shift with the counted cash (Z report); differences post to Cash short/over")
    @PostMapping("/sales/shifts/{id}/close")
    @RequirePermission("sales.shifts.write")
    public ShiftSummaryDto close(@PathVariable long id, @Valid @RequestBody CloseShiftRequest req) {
        return shifts.close(id, req);
    }

    @Operation(summary = "Cash into or out of your drawer, against another account")
    @PostMapping("/sales/shifts/current/cash")
    @ResponseStatus(HttpStatus.CREATED)
    @RequirePermission("sales.shifts.write")
    public CashMovementDto cash(@Valid @RequestBody CashMovementRequest req) {
        return shifts.cashMovement(req);
    }
}
