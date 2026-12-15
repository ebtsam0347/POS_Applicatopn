package com.pos.accounting.repository;

import com.pos.accounting.entity.JournalEntry;
import java.time.LocalDate;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface JournalEntryRepository extends JpaRepository<JournalEntry, Long> {

    @Query("""
            select e from JournalEntry e
            where e.entryDate between :from and :to
              and (:sourceType = '' or e.sourceType = :sourceType)
              and (:branchId = 0 or e.branchId = :branchId)
              and (:q = '' or upper(e.entryNo) like upper(concat('%', :q, '%'))
                   or lower(e.narration) like lower(concat('%', :q, '%'))
                   or upper(coalesce(e.reference, '')) like upper(concat('%', :q, '%')))
            order by e.entryDate desc, e.id desc
            """)
    Page<JournalEntry> search(@Param("from") LocalDate from, @Param("to") LocalDate to,
            @Param("sourceType") String sourceType, @Param("branchId") long branchId, @Param("q") String q,
            Pageable pageable);
}
