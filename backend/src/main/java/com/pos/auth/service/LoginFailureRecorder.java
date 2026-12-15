package com.pos.auth.service;

import com.pos.auth.config.AuthProperties;
import com.pos.auth.repository.UserRepository;
import com.pos.core.service.AuditService;
import java.time.LocalDateTime;
import java.util.Map;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

/**
 * Counts a wrong password in its own transaction, so the count survives the
 * 401 that rolls the caller back. The 5th wrong try locks the account.
 */
@Component
@RequiredArgsConstructor
public class LoginFailureRecorder {

    private final UserRepository users;
    private final AuthProperties props;
    private final AuditService audit;

    @Transactional(propagation = Propagation.REQUIRES_NEW)
    public void wrongPassword(long userId, String context) {
        users.findById(userId).ifPresent(u -> {
            int n = u.getFailedAttempts() + 1;
            u.setFailedAttempts(n);
            boolean locked = n >= props.lockout().maxFailedAttempts();
            if (locked) {
                u.setLockedUntil(LocalDateTime.now().plusMinutes(props.lockout().lockMinutes()));
                u.setFailedAttempts(0);
            }
            audit.record(u.getUsername(), context + ".failed", "user", u.getId(), null,
                    Map.of("reason", "WRONG_PASSWORD", "locked", locked));
        });
    }
}
