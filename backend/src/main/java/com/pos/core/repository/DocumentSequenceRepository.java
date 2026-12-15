package com.pos.core.repository;

import com.pos.core.entity.DocumentSequence;
import jakarta.persistence.LockModeType;
import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface DocumentSequenceRepository extends JpaRepository<DocumentSequence, Long> {

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("""
            select s from DocumentSequence s
            where s.docType = :docType and ((:branchId = 0 and s.branchId is null) or s.branchId = :branchId)
            """)
    Optional<DocumentSequence> lockFor(@Param("docType") String docType, @Param("branchId") long branchId);
}
