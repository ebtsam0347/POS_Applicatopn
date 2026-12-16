package com.pos.auth.config;

import java.time.Duration;
import org.springframework.boot.context.properties.ConfigurationProperties;

@ConfigurationProperties(prefix = "pos.auth")
public record AuthProperties(
        Jwt jwt,
        RefreshCookie refreshCookie,
        Lockout lockout,
        LoginRateLimit loginRateLimit,
        Duration overrideTokenTtl,
        BootstrapAdmin bootstrapAdmin) {

    public record Jwt(String issuer, Duration accessTokenTtl, Duration refreshTokenTtl,
                      String privateKeyLocation, String publicKeyLocation, String keyDir) {}

    public record RefreshCookie(String name, String path, boolean secure) {}

    public record Lockout(int maxFailedAttempts, int lockMinutes) {}

    public record LoginRateLimit(int maxAttemptsPerIp, int windowMinutes) {}

    public record BootstrapAdmin(String username, String password, String fullName) {}
}
