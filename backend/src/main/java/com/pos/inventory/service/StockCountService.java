package com.pos.inventory.service;

import com.pos.catalog.dto.response.VariantLookupDto;
import com.pos.catalog.service.ProductService;
import com.pos.common.error.ApiException;
import com.pos.common.security.CurrentUserHolder;
import com.pos.core.service.AuditService;
import com.pos.core.service.SequenceService;
import com.pos.inventory.dto.request.CountScanRequest;
import com.pos.inventory.dto.response.CountDto;
import com.pos.inventory.dto.response.StockDocDto;
import com.pos.inventory.entity.StockCount;
import com.pos.inventory.repository.StockCountRepository;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.Sort;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Physical stock count: start, scan or type quantities, then a manager approves.
 * Approval compares the counted quantity with the stock at that moment and posts
 * the differences as one COUNT adjustment. Only counted items are adjusted.
 */
@Service
@RequiredArgsConstructor
public class StockCountService {

    private final StockCountRepository counts;
    private final JdbcTemplate jdbc;
    private final ProductService products;
    private final StockService stock;
    private final AdjustmentService adjustments;
    private final SequenceService sequences;
    private final VariantInfo variants;
    private final AuditService audit;

    @Transactional
    public CountDto start(Long categoryId, String notes) {
        long branch = CurrentUserHolder.require().branchId();
        counts.findByBranchIdAndStatus(branch, "OPEN").ifPresent(c -> {
            throw ApiException.conflict("COUNT_ALREADY_OPEN", "Count " + c.getCountNo() + " is still open in this branch.");
        });
        StockCount c = new StockCount();
        c.setCountNo(sequences.nextForBranch("STOCK_COUNT", branch, "CNT"));
        c.setBranchId(branch);
        c.setStatus("OPEN");
        c.setCategoryId(categoryId);
        c.setNotes(notes == null || notes.isBlank() ? null : notes.trim());
        counts.save(c);
        audit.record("count.started", "count", c.getId(), null, Map.of("number", c.getCountNo()));
        return dto(c);
    }

    @Transactional
    public CountDto scan(long countId, CountScanRequest req) {
        StockCount c = requireOpen(countId);
        if (req.code() != null && !req.code().isBlank()) {
            VariantLookupDto v = products.lookup(req.code());
            int add = req.add() == null ? 1 : req.add();
            jdbc.update("""
                    insert into inventory.stock_count_lines (count_id, variant_id, counted_qty) values (?, ?, greatest(?, 0))
                    on conflict (count_id, variant_id) do update
                    set counted_qty = greatest(inventory.stock_count_lines.counted_qty + ?, 0)""",
                    c.getId(), v.variantId(), add, add);
        } else if (req.variantId() != null && req.countedQty() != null) {
            variants.require(List.of(req.variantId()));
            jdbc.update("""
                    insert into inventory.stock_count_lines (count_id, variant_id, counted_qty) values (?, ?, ?)
                    on conflict (count_id, variant_id) do update set counted_qty = excluded.counted_qty""",
                    c.getId(), req.variantId(), req.countedQty());
        } else {
            throw ApiException.badRequest("SCAN_EMPTY", "Scan a barcode or enter a quantity.");
        }
        return dto(c);
    }

    @Transactional
    public CountDto approve(long countId) {
        StockCount c = requireOpen(countId);
        List<StockService.Change> diffs = new ArrayList<>();
        for (CountDto.Line l : lines(c)) {
            int system = stock.lock(c.getBranchId(), l.variantId()).qty();
            int diff = l.countedQty() - system;
            if (diff != 0) diffs.add(new StockService.Change(l.variantId(), diff, null));
        }
        if (!diffs.isEmpty()) {
            StockDocDto adj = adjustments.post(c.getBranchId(), "COUNT", LocalDate.now(),
                    "Stock count " + c.getCountNo(), diffs);
            c.setAdjustmentId(adj.id());
        }
        c.setStatus("APPROVED");
        c.setApprovedAt(LocalDateTime.now());
        c.setApprovedBy(CurrentUserHolder.actor());
        audit.record("count.approved", "count", c.getId(), null, Map.of("number", c.getCountNo(), "differences", diffs.size()));
        return dto(c);
    }

    @Transactional
    public CountDto cancel(long countId) {
        StockCount c = requireOpen(countId);
        c.setStatus("CANCELLED");
        audit.record("count.cancelled", "count", c.getId(), null, Map.of("number", c.getCountNo()));
        return dto(c);
    }

    @Transactional(readOnly = true)
    public CountDto get(long id) {
        return dto(require(id));
    }

    @Transactional(readOnly = true)
    public List<CountDto> recent() {
        long branch = CurrentUserHolder.require().branchId();
        return counts.findAll(Sort.by(Sort.Direction.DESC, "id")).stream()
                .filter(c -> c.getBranchId() == branch).limit(50)
                .map(c -> new CountDto(c.getId(), c.getCountNo(), c.getBranchId(), c.getStatus(), c.getNotes(),
                        c.getCategoryId(), c.getAdjustmentId(), c.getCreatedAt(), c.getCreatedBy(), c.getApprovedAt(),
                        c.getApprovedBy(), List.of()))
                .toList();
    }

    private List<CountDto.Line> lines(StockCount c) {
        List<long[]> raw = jdbc.query("""
                select l.variant_id, l.counted_qty, coalesce(s.qty, 0)
                from inventory.stock_count_lines l
                left join inventory.stock_levels s on s.variant_id = l.variant_id and s.branch_id = ?
                where l.count_id = ? order by l.variant_id""",
                (rs, i) -> new long[]{rs.getLong(1), rs.getInt(2), rs.getInt(3)}, c.getBranchId(), c.getId());
        var info = variants.of(raw.stream().map(r -> r[0]).toList());
        return raw.stream().map(r -> {
            var v = info.get(r[0]);
            return new CountDto.Line(r[0], v.sku(), v.barcode(), v.label(), (int) r[1], (int) r[2], (int) (r[1] - r[2]));
        }).toList();
    }

    private CountDto dto(StockCount c) {
        return new CountDto(c.getId(), c.getCountNo(), c.getBranchId(), c.getStatus(), c.getNotes(), c.getCategoryId(),
                c.getAdjustmentId(), c.getCreatedAt(), c.getCreatedBy(), c.getApprovedAt(), c.getApprovedBy(), lines(c));
    }

    private StockCount require(long id) {
        return counts.findById(id).orElseThrow(() -> ApiException.notFound("COUNT_NOT_FOUND", "Count not found."));
    }

    private StockCount requireOpen(long id) {
        StockCount c = require(id);
        if (!"OPEN".equals(c.getStatus())) {
            throw ApiException.conflict("COUNT_CLOSED", "This count is already " + c.getStatus().toLowerCase() + ".");
        }
        if (c.getBranchId() != CurrentUserHolder.require().branchId()) {
            throw ApiException.forbidden("OTHER_BRANCH", "This count belongs to another branch.");
        }
        return c;
    }
}
