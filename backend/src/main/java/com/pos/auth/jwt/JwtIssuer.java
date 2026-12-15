package com.pos.auth.jwt;

import com.pos.auth.config.AuthProperties;
import io.jsonwebtoken.Jwts;
import java.time.Instant;
import java.util.Date;
import java.util.List;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

/** Issues the 15-minute access token. Claims mirror FSHRMS plus the working branch. */
@Component
@RequiredArgsConstructor
public class JwtIssuer {

    private final AuthKeys keys;
    private final AuthProperties props;

    public Issued issue(long userId, String username, String fullName, long sessionId, long branchId,
            List<String> roles, List<String> permissions, boolean passwordChangeRequired) {
        Instant now = Instant.now();
        Instant exp = now.plus(props.jwt().accessTokenTtl());
        var builder = Jwts.builder()
                .header().keyId(keys.keyId()).and()
                .issuer(props.jwt().issuer())
                .subject(String.valueOf(userId))
                .id(UUID.randomUUID().toString())
                .issuedAt(Date.from(now))
                .expiration(Date.from(exp))
                .claim("username", username)
                .claim("name", fullName)
                .claim("sid", sessionId)
                .claim("branchId", branchId)
                .claim("roles", roles)
                .claim("permissions", permissions);
        if (passwordChangeRequired) {
            builder.claim("pwChange", true);
        }
        return new Issued(builder.signWith(keys.privateKey(), Jwts.SIG.RS256).compact(), exp);
    }

    public record Issued(String token, Instant expiresAt) {}
}
