package com.pos.auth.controller;

import com.pos.auth.config.AuthProperties;
import jakarta.servlet.http.HttpServletResponse;
import java.time.Duration;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpHeaders;
import org.springframework.http.ResponseCookie;
import org.springframework.stereotype.Component;

/** The refresh token lives only in this httpOnly, SameSite=Strict cookie, scoped to /api/auth. */
@Component
@RequiredArgsConstructor
public class RefreshCookies {

    private final AuthProperties props;

    public void set(HttpServletResponse res, String token) {
        write(res, token, props.jwt().refreshTokenTtl());
    }

    public void clear(HttpServletResponse res) {
        write(res, "", Duration.ZERO);
    }

    public String name() {
        return props.refreshCookie().name();
    }

    private void write(HttpServletResponse res, String value, Duration maxAge) {
        ResponseCookie c = ResponseCookie.from(props.refreshCookie().name(), value)
                .httpOnly(true)
                .secure(props.refreshCookie().secure())
                .sameSite("Strict")
                .path(props.refreshCookie().path())
                .maxAge(maxAge)
                .build();
        res.addHeader(HttpHeaders.SET_COOKIE, c.toString());
    }
}
