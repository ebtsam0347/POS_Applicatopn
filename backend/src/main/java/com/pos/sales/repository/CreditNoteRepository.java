package com.pos.sales.repository;

import com.pos.sales.entity.CreditNote;
import jakarta.persistence.LockModeType;
import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface CreditNoteRepository extends JpaRepository<CreditNote, Long> {

    Optional<CreditNote> findByNoteNoIgnoreCase(String noteNo);

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select c from CreditNote c where upper(c.noteNo) = upper(:no)")
    Optional<CreditNote> lockByNo(@Param("no") String no);

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select c from CreditNote c where c.id = :id")
    Optional<CreditNote> lockById(@Param("id") long id);
}
