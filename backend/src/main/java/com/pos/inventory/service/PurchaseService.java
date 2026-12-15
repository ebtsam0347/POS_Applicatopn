package com.pos.inventory.service;

import com.pos.common.error.ApiException;
import com.pos.common.security.CurrentUserHolder;
import com.pos.core.service.AuditService;
import com.pos.core.service.SequenceService;
import com.pos.inventory.dto.request.LineRequest;
import com.pos.inventory.dto.request.PurchaseRequest;
import com.pos.inventory.dto.request.PurchaseReturnRequest;
import com.pos.inventory.dto.response.DocLineDto;
import com.pos.inventory.dto.response.StockDocDto;
import com.pos.inventory.entity.Purchase;
import com.pos.inventory.entity.PurchaseLine;
import com.pos.inventory.entity.PurchaseReturn;
import com.pos.inventory.entity.PurchaseReturnLine;
import com.pos.inventory.repository.PurchaseLineRepository;
import com.pos.inventory.repository.PurchaseRepository;
import com.pos.inventory.repository.PurchaseReturnLineRepository;
import com.pos.inventory.repository.PurchaseReturnRepository;
import com.pos.party.entity.Supplier;
import com.pos.party.repository.SupplierRepository;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** Goods received (GRN) and returns to suppliers, with their stock and journal postings. */
@Service
@RequiredArgsConstructor
public class PurchaseService {

    private final PurchaseRepository purchases;
    private final PurchaseLineRepository purchaseLines;
    private final PurchaseReturnRepository returns;
    private final PurchaseReturnLineRepository returnLines;
    private final SupplierRepository suppliers;
    private final StockService stock;
    private final InventoryPosting posting;
    private final SequenceService sequences;
    private final VariantInfo variants;
    private final AuditService audit;

    @Transactional
    public StockDocDto receive(PurchaseRequest req) {
        long branch = CurrentUserHolder.require().branchId();
        Supplier s = activeSupplier(req.supplierId());
        String invoice = blank(req.supplierInvoiceNo());
        if (invoice != null && purchases.invoiceExists(s.getId(), invoice)) {
            throw ApiException.conflict("INVOICE_ALREADY_ENTERED",
                    "Invoice " + invoice + " from " + s.getName() + " is already entered.");
        }
        variants.require(req.lines().stream().map(LineRequest::variantId).toList());
        BigDecimal total = BigDecimal.ZERO;
        for (LineRequest l : req.lines()) {
            if (l.qty() <= 0) throw ApiException.badRequest("QTY_POSITIVE", "Quantities must be more than zero.");
            if (l.unitCost() == null) throw ApiException.badRequest("COST_REQUIRED", "Enter the cost of every item.");
            total = total.add(money(l.unitCost()).multiply(BigDecimal.valueOf(l.qty())));
        }
        if (total.signum() <= 0) throw ApiException.badRequest("TOTAL_ZERO", "The purchase total must be more than zero.");

        Purchase p = new Purchase();
        p.setPurchaseNo(sequences.nextForBranch("PURCHASE", branch, "GRN"));
        p.setBranchId(branch);
        p.setSupplierId(s.getId());
        p.setSupplierInvoiceNo(invoice);
        p.setPurchaseDate(req.date());
        p.setDueDate(req.date().plusDays(s.getPaymentTermsDays()));
        p.setTotal(total);
        p.setNotes(blank(req.notes()));
        purchases.save(p);

        int n = 0;
        List<StockService.Change> changes = new ArrayList<>();
        for (LineRequest l : req.lines()) {
            PurchaseLine pl = new PurchaseLine();
            pl.setPurchaseId(p.getId());
            pl.setLineNo(++n);
            pl.setVariantId(l.variantId());
            pl.setQty(l.qty());
            pl.setUnitCost(money(l.unitCost()));
            pl.setLineTotal(money(l.unitCost()).multiply(BigDecimal.valueOf(l.qty())));
            purchaseLines.save(pl);
            changes.add(new StockService.Change(l.variantId(), l.qty(), money(l.unitCost())));
        }
        stock.apply(branch, changes, "PURCHASE", "PURCHASE", p.getId(), p.getPurchaseNo());
        p.setJournalEntryId(posting.purchase(p.getPurchaseDate(), branch, p.getId(), p.getPurchaseNo(), s.getId(),
                s.getName(), total).getId());
        audit.record("purchase.received", "purchase", p.getId(), null,
                Map.of("number", p.getPurchaseNo(), "supplier", s.getName(), "total", total));
        return purchaseDto(p);
    }

    @Transactional
    public StockDocDto returnToSupplier(PurchaseReturnRequest req) {
        long branch = CurrentUserHolder.require().branchId();
        Supplier s = suppliers.findById(req.supplierId())
                .orElseThrow(() -> ApiException.notFound("SUPPLIER_NOT_FOUND", "Supplier not found."));
        if (req.purchaseId() != null) {
            Purchase p = purchases.findById(req.purchaseId())
                    .orElseThrow(() -> ApiException.notFound("PURCHASE_NOT_FOUND", "Purchase not found."));
            if (!p.getSupplierId().equals(s.getId())) {
                throw ApiException.badRequest("PURCHASE_OTHER_SUPPLIER", "That purchase is from another supplier.");
            }
        }
        variants.require(req.lines().stream().map(LineRequest::variantId).toList());
        // Lock in item-id order first (same order as StockService), then read average costs.
        req.lines().stream().map(LineRequest::variantId).distinct().sorted().forEach(id -> stock.lock(branch, id));
        // Price per piece: what the supplier credits, default our average cost.
        List<BigDecimal> prices = new ArrayList<>();
        BigDecimal credit = BigDecimal.ZERO;
        for (LineRequest l : req.lines()) {
            if (l.qty() <= 0) throw ApiException.badRequest("QTY_POSITIVE", "Quantities must be more than zero.");
            BigDecimal price = l.unitCost() != null ? money(l.unitCost())
                    : money(stock.lock(branch, l.variantId()).avgCost());
            prices.add(price);
            credit = credit.add(price.multiply(BigDecimal.valueOf(l.qty())));
        }
        if (credit.signum() <= 0) {
            throw ApiException.badRequest("TOTAL_ZERO", "Enter the price the supplier credits for the returned items.");
        }
        PurchaseReturn r = new PurchaseReturn();
        r.setReturnNo(sequences.nextForBranch("PURCHASE_RETURN", branch, "PRN"));
        r.setBranchId(branch);
        r.setSupplierId(s.getId());
        r.setPurchaseId(req.purchaseId());
        r.setReturnDate(req.date());
        r.setReason(req.reason().trim());
        r.setTotal(credit);
        returns.save(r);

        List<StockService.Change> changes = new ArrayList<>();
        for (int i = 0; i < req.lines().size(); i++) {
            LineRequest l = req.lines().get(i);
            PurchaseReturnLine rl = new PurchaseReturnLine();
            rl.setReturnId(r.getId());
            rl.setLineNo(i + 1);
            rl.setVariantId(l.variantId());
            rl.setQty(l.qty());
            rl.setUnitCost(prices.get(i));
            rl.setLineTotal(prices.get(i).multiply(BigDecimal.valueOf(l.qty())));
            returnLines.save(rl);
            changes.add(new StockService.Change(l.variantId(), -l.qty(), null));
        }
        List<StockService.Applied> applied = stock.apply(branch, changes, "PURCHASE_RETURN", "PURCHASE_RETURN",
                r.getId(), r.getReturnNo());
        BigDecimal stockValue = applied.stream().map(x -> x.value().negate()).reduce(BigDecimal.ZERO, BigDecimal::add);
        r.setJournalEntryId(posting.purchaseReturn(req.date(), branch, r.getId(), r.getReturnNo(), s.getId(),
                s.getName(), credit, stockValue).getId());
        audit.record("purchase.returned", "purchase-return", r.getId(), r.getReason(),
                Map.of("number", r.getReturnNo(), "supplier", s.getName(), "total", credit));
        return returnDto(r);
    }

    @Transactional(readOnly = true)
    public StockDocDto getReturn(long id) {
        return returnDto(returns.findById(id)
                .orElseThrow(() -> ApiException.notFound("RETURN_NOT_FOUND", "Return not found.")));
    }

    StockDocDto returnDto(PurchaseReturn r) {
        List<PurchaseReturnLine> ls = returnLines.findByReturnIdOrderByLineNoAsc(r.getId());
        var info = variants.of(ls.stream().map(PurchaseReturnLine::getVariantId).toList());
        return new StockDocDto(r.getId(), r.getReturnNo(), "PURCHASE_RETURN", r.getReturnDate(), r.getBranchId(),
                r.getSupplierId(), supplierName(r.getSupplierId()), null, r.getReason(), r.getTotal(), null,
                r.getJournalEntryId(), r.getCreatedAt(), r.getCreatedBy(),
                ls.stream().map(l -> new DocLineDto(l.getLineNo(), l.getVariantId(), info.get(l.getVariantId()).sku(),
                        info.get(l.getVariantId()).label(), l.getQty(), l.getUnitCost(), l.getLineTotal())).toList());
    }

    @Transactional(readOnly = true)
    public StockDocDto getPurchase(long id) {
        return purchaseDto(purchases.findById(id)
                .orElseThrow(() -> ApiException.notFound("PURCHASE_NOT_FOUND", "Purchase not found.")));
    }

    StockDocDto purchaseDto(Purchase p) {
        List<PurchaseLine> ls = purchaseLines.findByPurchaseIdOrderByLineNoAsc(p.getId());
        var info = variants.of(ls.stream().map(PurchaseLine::getVariantId).toList());
        return new StockDocDto(p.getId(), p.getPurchaseNo(), "PURCHASE", p.getPurchaseDate(), p.getBranchId(),
                p.getSupplierId(), supplierName(p.getSupplierId()), p.getSupplierInvoiceNo(), p.getNotes(), p.getTotal(),
                p.getDueDate(), p.getJournalEntryId(), p.getCreatedAt(), p.getCreatedBy(),
                ls.stream().map(l -> new DocLineDto(l.getLineNo(), l.getVariantId(), info.get(l.getVariantId()).sku(),
                        info.get(l.getVariantId()).label(), l.getQty(), l.getUnitCost(), l.getLineTotal())).toList());
    }

    private Supplier activeSupplier(long id) {
        Supplier s = suppliers.findById(id)
                .orElseThrow(() -> ApiException.notFound("SUPPLIER_NOT_FOUND", "Supplier not found."));
        if (!s.isActive()) throw ApiException.badRequest("SUPPLIER_INACTIVE", s.getName() + " is switched off.");
        return s;
    }

    String supplierName(Long id) {
        return id == null ? null : suppliers.findById(id).map(Supplier::getName).orElse(null);
    }

    static BigDecimal money(BigDecimal v) {
        return v.setScale(2, RoundingMode.HALF_UP);
    }

    private static String blank(String s) {
        return s == null || s.isBlank() ? null : s.trim();
    }
}
