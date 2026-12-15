package com.pos.common.security;

import jakarta.servlet.http.HttpServletRequest;
import org.springframework.web.context.request.RequestContextHolder;
import org.springframework.web.context.request.ServletRequestAttributes;

/** Caller IP and user agent. Behind Caddy, forward-headers-strategy fills getRemoteAddr. */
public final class ClientInfo {

    private ClientInfo() {}

    public static String ip() {
        HttpServletRequest req = current();
        return req == null ? null : truncate(req.getRemoteAddr(), 45);
    }

    public static String userAgent() {
        HttpServletRequest req = current();
        return req == null ? null : truncate(req.getHeader("User-Agent"), 300);
    }

    private static HttpServletRequest current() {
        return RequestContextHolder.getRequestAttributes() instanceof ServletRequestAttributes a
                ? a.getRequest() : null;
    }

    private static String truncate(String s, int max) {
        return s == null || s.length() <= max ? s : s.substring(0, max);
    }
}
