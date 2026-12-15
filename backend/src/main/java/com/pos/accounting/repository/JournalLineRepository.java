package com.pos.accounting.repository;

import com.pos.accounting.entity.JournalLine;
import java.util.List;
import org.springframework.data.jpa.repository.JpaRepository;

public interface JournalLineRepository extends JpaRepository<JournalLine, Long> {

    List<JournalLine> findByEntryIdOrderByLineNoAsc(long entryId);

    boolean existsByAccountId(long accountId);
}
