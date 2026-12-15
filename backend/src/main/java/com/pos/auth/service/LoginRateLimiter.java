package com.pos.auth.service;

import com.pos.auth.config.AuthProperties;
import com.pos.common.error.ApiException;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayDeque;
import java.util.Deque;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import lombok.RequiredArgsConstructor;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

/**
 * Caps password attempts per IP address (sign-in, screen unlock, manager
 * override). In memory: one app, one shop; a restart simply resets it.
 */
@Component
@RequiredArgsConstructor
public class LoginRateLimiter {

    private final AuthProperties props;
    private final Map<String, Deque<Instant>> attempts = new ConcurrentHashMap<>();

    public void check(String ip) {
        String key = ip == null ? "unknown" : ip;
        Instant now = Instant.now();
        Instant cutoff = now.minus(Duration.ofMinutes(props.loginRateLimit().windowMinutes()));
        Deque<Instant> q = attempts.computeIfAbsent(key, k -> new ArrayDeque<>());
        synchronized (q) {
            while (!q.isEmpty() && q.peekFirst().isBefore(cutoff)) {
                q.pollFirst();
            }
            if (q.size() >= props.loginRateLimit().maxAttemptsPerIp()) {
                throw ApiException.tooManyRequests("TOO_MANY_ATTEMPTS",
                        "Too many attempts from this device. Wait a few minutes and try again.");
            }
            q.addLast(now);
        }
    }

    @Scheduled(fixedDelay = 600_000)
    void prune() {
        Instant cutoff = Instant.now().minus(Duration.ofMinutes(props.loginRateLimit().windowMinutes()));
        attempts.entrySet().removeIf(e -> {
            synchronized (e.getValue()) {
                return e.getValue().isEmpty() || e.getValue().peekLast().isBefore(cutoff);
            }
        });
    }
}
