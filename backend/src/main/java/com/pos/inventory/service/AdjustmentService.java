package com.pos.inventory.service;

import com.pos.accounting.entity.JournalEntry;
import com.pos.common.error.ApiException;
import com.pos.common.security.CurrentUserHolder;
import com.pos.core.service.AuditService;
import com.pos.core.service.SequenceService;
import com.pos.inventory.dto.request.AdjustmentRequest;
import com.pos.inventory.dto.request.LineRequest;
import com.pos.inventory.dto.response.DocLineDto;
import com.pos.inventory.dto.response.StockDocDto;
import com.pos.inventory.entity.Adjustment;
import com.pos.inventory.entity.AdjustmentLine;
import com.pos.inventory.repository.AdjustmentLineRepository;
import com.pos.inventory.repository.AdjustmentRepository;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.LocalDate;
import java.util.List;
import java.util.Map;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** Opening stock, damaged or found items, and approved counts. */
@Service
@RequiredArgsConstructor
public class AdjustmentService {

    private final AdjustmentRepository adjustments;
    private final AdjustmentLineRepository lines;
    private final StockService stock;
    private final InventoryPosting posting;
    private final SequenceService sequences;
    private final VariantInfo variants;
    private final AuditService audit;

    @Transactional
    public StockDocDto create(AdjustmentRequest req) {
        long branch = CurrentUserHolder.require().branchId();
        if ("OPENING".equals(req.kind())) {
            for (LineRequest l : req.lines()) {
                if (l.qty() <= 0 || l.unitCost() == null) {
                    throw ApiException.badRequest("OPENING_NEEDS_COST",
                            "Opening stock lines need a positive quantity and the cost per piece.");
                }
            }
        }
        return post(branch, req.kind(), req.date(), req.reason(), req.lines().stream()
                .map(l -> new StockService.Change(l.variantId(), l.qty(), l.unitCost())).toList());
    }

    /** Shared with stock counts. */
    @Transactional
    public StockDocDto post(long branch, String kind, LocalDate date, String reason, List<StockService.Change> changes) {
        List<StockService.Change> nonZero = changes.stream().filter(c -> c.qty() != 0).toList();
        if (nonZero.isEmpty()) throw ApiException.badRequest("NOTHING_TO_ADJUST", "No quantities to change.");
        variants.require(nonZero.stream().map(StockService.Change::variantId).toList());

        Adjustment a = new Adjustment();
        a.setAdjustmentNo(sequences.nextForBranch("ADJUSTMENT", branch, "ADJ"));
        a.setBranchId(branch);
        a.setAdjustmentDate(date);
        a.setKind(kind);
        a.setReason(reason.trim());
        a.setTotalValue(BigDecimal.ZERO);
        adjustments.save(a);

        String movement = "OPENING".equals(kind) ? "OPENING" : "COUNT".equals(kind) ? "COUNT" : "ADJUSTMENT";
        List<StockService.Applied> applied = stock.apply(branch, nonZero, movement, "ADJUSTMENT", a.getId(), a.getAdjustmentNo());
        BigDecimal in = BigDecimal.ZERO;
        BigDecimal out = BigDecimal.ZERO;
        int n = 0;
        for (StockService.Applied x : applied) {
            AdjustmentLine l = new AdjustmentLine();
            l.setAdjustmentId(a.getId());
            l.setLineNo(++n);
            l.setVariantId(x.variantId());
            l.setQtyChange(x.qtyChange());
            l.setUnitCost(x.unitCost().setScale(4, RoundingMode.HALF_UP));
            l.setValue(x.value());
            lines.save(l);
            if (x.value().signum() > 0) in = in.add(x.value());
            else out = out.add(x.value().negate());
        }
        a.setTotalValue(in.subtract(out));
        JournalEntry je = posting.adjustment(date, branch, a.getId(), a.getAdjustmentNo(), kind, a.getReason(), in, out);
        if (je != null) a.setJournalEntryId(je.getId());
        audit.record("stock.adjusted", "adjustment", a.getId(), a.getReason(),
                Map.of("number", a.getAdjustmentNo(), "kind", kind, "valueIn", in, "valueOut", out));
        return dto(a);
    }

    @Transactional(readOnly = true)
    public StockDocDto get(long id) {
        return dto(adjustments.findById(id)
                .orElseThrow(() -> ApiException.notFound("ADJUSTMENT_NOT_FOUND", "Adjustment not found.")));
    }

    StockDocDto dto(Adjustment a) {
        List<AdjustmentLine> ls = lines.findByAdjustmentIdOrderByLineNoAsc(a.getId());
        var info = variants.of(ls.stream().map(AdjustmentLine::getVariantId).toList());
        return new StockDocDto(a.getId(), a.getAdjustmentNo(), a.getKind(), a.getAdjustmentDate(), a.getBranchId(), null,
                null, null, a.getReason(), a.getTotalValue(), null, a.getJournalEntryId(), a.getCreatedAt(), a.getCreatedBy(),
                ls.stream().map(l -> new DocLineDto(l.getLineNo(), l.getVariantId(), info.get(l.getVariantId()).sku(),
                        info.get(l.getVariantId()).label(), l.getQtyChange(), l.getUnitCost().setScale(2, RoundingMode.HALF_UP),
                        l.getValue())).toList());
    }
}
