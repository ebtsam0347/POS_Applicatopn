package com.pos.auth.repository;

import com.pos.auth.entity.OverrideToken;
import jakarta.persistence.LockModeType;
import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface OverrideTokenRepository extends JpaRepository<OverrideToken, Long> {

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select o from OverrideToken o where o.tokenHash = :hash")
    Optional<OverrideToken> findByHashForUpdate(@Param("hash") String hash);
}
