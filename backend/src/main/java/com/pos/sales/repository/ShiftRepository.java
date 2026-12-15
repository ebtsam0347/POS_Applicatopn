package com.pos.sales.repository;

import com.pos.sales.entity.Shift;
import jakarta.persistence.LockModeType;
import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface ShiftRepository extends JpaRepository<Shift, Long> {

    @Query("select s from Shift s where s.userId = :userId and s.branchId = :branchId and s.status = 'OPEN'")
    Optional<Shift> findOpen(@Param("userId") long userId, @Param("branchId") long branchId);

    /** The caller's open shift, locked, so it can't be closed while a bill is being saved. */
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select s from Shift s where s.userId = :userId and s.branchId = :branchId and s.status = 'OPEN'")
    Optional<Shift> findOpenForUpdate(@Param("userId") long userId, @Param("branchId") long branchId);

    /** Locks the shift so a bill can't be added while it is being closed. */
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select s from Shift s where s.id = :id")
    Optional<Shift> lockById(@Param("id") long id);
}
