package com.pos.catalog.repository;

import com.pos.catalog.entity.PriceHistory;
import java.util.List;
import org.springframework.data.jpa.repository.JpaRepository;

public interface PriceHistoryRepository extends JpaRepository<PriceHistory, Long> {

    List<PriceHistory> findByVariantIdOrderByChangedAtDesc(long variantId);
}
