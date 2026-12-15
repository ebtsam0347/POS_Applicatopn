package com.pos.auth.repository;

import com.pos.auth.entity.Session;
import java.time.LocalDateTime;
import java.util.List;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface SessionRepository extends JpaRepository<Session, Long> {

    @Query("""
            select s from Session s
            where s.userId = :userId and s.revokedAt is null and s.expiresAt > :now
            order by s.lastUsedAt desc
            """)
    List<Session> findActiveByUser(@Param("userId") long userId, @Param("now") LocalDateTime now);

    @Modifying
    @Query("""
            update Session s set s.revokedAt = :now, s.revokedReason = :reason
            where s.userId = :userId and s.revokedAt is null
            """)
    int revokeAllForUser(@Param("userId") long userId, @Param("now") LocalDateTime now,
            @Param("reason") String reason);
}
