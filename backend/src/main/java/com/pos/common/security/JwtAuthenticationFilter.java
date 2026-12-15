package com.pos.common.security;

import io.jsonwebtoken.Claims;
import io.jsonwebtoken.JwtException;
import io.jsonwebtoken.JwtParser;
import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import java.io.IOException;
import java.util.Collection;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import lombok.extern.slf4j.Slf4j;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.context.SecurityContext;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.web.filter.OncePerRequestFilter;

/**
 * Reads "Authorization: Bearer ..." and fills {@link CurrentUserHolder}. A user
 * who must change their password can reach only the endpoints that let them do it.
 * Not a Spring bean on purpose: SecurityConfig adds it to the security chain only.
 */
@Slf4j
public class JwtAuthenticationFilter extends OncePerRequestFilter {

    private static final Set<String> ALLOWED_DURING_PASSWORD_CHANGE =
            Set.of("/auth/me", "/auth/me/password", "/auth/logout", "/auth/refresh");

    private final JwtParser parser;

    public JwtAuthenticationFilter(JwtParser parser) {
        this.parser = parser;
    }

    @Override
    protected void doFilterInternal(HttpServletRequest req, HttpServletResponse res, FilterChain chain)
            throws ServletException, IOException {
        String header = req.getHeader("Authorization");
        try {
            if (header != null && header.startsWith("Bearer ")) {
                CurrentUser user = parse(header.substring(7));
                if (user != null) {
                    if (user.passwordChangeRequired()
                            && !ALLOWED_DURING_PASSWORD_CHANGE.contains(req.getRequestURI())) {
                        writeProblem(res, req, HttpStatus.FORBIDDEN, "PASSWORD_CHANGE_REQUIRED",
                                "Please change your password first.");
                        return;
                    }
                    CurrentUserHolder.set(user);
                    SecurityContext ctx = SecurityContextHolder.createEmptyContext();
                    ctx.setAuthentication(UsernamePasswordAuthenticationToken.authenticated(user, null, List.of()));
                    SecurityContextHolder.setContext(ctx);
                }
            }
            chain.doFilter(req, res);
        } finally {
            CurrentUserHolder.clear();
            SecurityContextHolder.clearContext();
        }
    }

    private CurrentUser parse(String token) {
        try {
            Claims c = parser.parseSignedClaims(token).getPayload();
            return new CurrentUser(
                    Long.parseLong(c.getSubject()),
                    c.get("username", String.class),
                    c.get("name", String.class),
                    number(c.get("sid")),
                    number(c.get("branchId")),
                    strings(c.get("roles")),
                    strings(c.get("permissions")),
                    Boolean.TRUE.equals(c.get("pwChange", Boolean.class)));
        } catch (JwtException | IllegalArgumentException e) {
            log.debug("Rejected access token: {}", e.toString());
            return null;
        }
    }

    private static long number(Object v) {
        return v instanceof Number n ? n.longValue() : 0L;
    }

    private static Set<String> strings(Object v) {
        Set<String> out = new HashSet<>();
        if (v instanceof Collection<?> c) {
            c.forEach(x -> out.add(String.valueOf(x)));
        }
        return Set.copyOf(out);
    }

    /** Same problem-JSON shape as GlobalExceptionHandler; messages here are fixed text. */
    static void writeProblem(HttpServletResponse res, HttpServletRequest req, HttpStatus status, String code,
            String message) throws IOException {
        res.setStatus(status.value());
        res.setContentType(MediaType.APPLICATION_PROBLEM_JSON_VALUE);
        res.setCharacterEncoding("UTF-8");
        res.getWriter().write("{\"type\":\"about:blank\",\"title\":\"" + status.getReasonPhrase()
                + "\",\"status\":" + status.value() + ",\"detail\":\"" + message
                + "\",\"instance\":\"" + req.getRequestURI().replace("\"", "") + "\",\"code\":\"" + code + "\"}");
    }
}
