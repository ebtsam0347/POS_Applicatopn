package com.pos.auth.controller;

import com.pos.auth.dto.request.LoginRequest;
import com.pos.auth.dto.response.AuthResponse;
import com.pos.auth.service.AuthService;
import com.pos.common.error.ApiException;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.security.SecurityRequirements;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.servlet.http.Cookie;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import jakarta.validation.Valid;
import java.util.Arrays;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

@Tag(name = "Auth")
@SecurityRequirements
@RestController
@RequestMapping("/auth")
@RequiredArgsConstructor
public class AuthController {

    private final AuthService auth;
    private final RefreshCookies cookies;

    @Operation(summary = "Sign in; sets the refresh cookie and returns an access token")
    @PostMapping("/login")
    public AuthResponse login(@Valid @RequestBody LoginRequest req, HttpServletResponse res) {
        AuthService.Result r = auth.login(req);
        cookies.set(res, r.refreshToken());
        return r.body();
    }

    @Operation(summary = "New access token from the refresh cookie (the cookie is replaced)")
    @PostMapping("/refresh")
    public AuthResponse refresh(HttpServletRequest req, HttpServletResponse res) {
        try {
            AuthService.Result r = auth.refresh(readCookie(req));
            cookies.set(res, r.refreshToken());
            return r.body();
        } catch (ApiException e) {
            cookies.clear(res);
            throw e;
        }
    }

    public record SwitchBranchRequest(@jakarta.validation.constraints.NotNull Long branchId) {}

    @Operation(summary = "Work in another of your branches (new session; the refresh cookie is replaced)")
    @PostMapping("/branch")
    public AuthResponse switchBranch(@Valid @RequestBody SwitchBranchRequest body, HttpServletRequest req,
            HttpServletResponse res) {
        AuthService.Result r = auth.switchBranch(body.branchId(), readCookie(req));
        cookies.set(res, r.refreshToken());
        return r.body();
    }

    @Operation(summary = "Sign out this device")
    @PostMapping("/logout")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void logout(HttpServletRequest req, HttpServletResponse res) {
        auth.logout(readCookie(req));
        cookies.clear(res);
    }

    private String readCookie(HttpServletRequest req) {
        Cookie[] all = req.getCookies();
        if (all == null) {
            return null;
        }
        return Arrays.stream(all).filter(c -> cookies.name().equals(c.getName()))
                .map(Cookie::getValue).findFirst().orElse(null);
    }
}
