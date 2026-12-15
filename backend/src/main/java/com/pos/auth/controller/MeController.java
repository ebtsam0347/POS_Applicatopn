package com.pos.auth.controller;

import com.pos.auth.dto.request.ChangePasswordRequest;
import com.pos.auth.dto.request.OverrideRequest;
import com.pos.auth.dto.request.VerifyPasswordRequest;
import com.pos.auth.dto.response.AuthResponse;
import com.pos.auth.dto.response.MeDto;
import com.pos.auth.dto.response.OverrideTokenDto;
import com.pos.auth.dto.response.SessionDto;
import com.pos.auth.entity.Session;
import com.pos.auth.service.AuthService;
import com.pos.auth.service.OverrideService;
import com.pos.auth.service.SessionService;
import com.pos.common.error.ApiException;
import com.pos.common.security.CurrentUser;
import com.pos.common.security.CurrentUserHolder;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import java.util.List;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

/** Endpoints every signed-in user has for their own account. */
@Tag(name = "My account")
@RestController
@RequestMapping("/auth")
@RequiredArgsConstructor
public class MeController {

    private final AuthService auth;
    private final SessionService sessions;
    private final OverrideService overrides;

    @Operation(summary = "Who am I, my branch and my permissions")
    @GetMapping("/me")
    public MeDto me() {
        return auth.me();
    }

    @Operation(summary = "Change my password; returns a fresh access token")
    @PostMapping("/me/password")
    public AuthResponse changePassword(@Valid @RequestBody ChangePasswordRequest req) {
        return auth.changePassword(req);
    }

    @Operation(summary = "Check my password to unlock an idle screen")
    @PostMapping("/me/verify-password")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void verifyPassword(@Valid @RequestBody VerifyPasswordRequest req) {
        auth.verifyPassword(req.password());
    }

    @Operation(summary = "My signed-in devices")
    @GetMapping("/me/sessions")
    public List<SessionDto> mySessions() {
        CurrentUser me = CurrentUserHolder.require();
        return sessions.active(me.id()).stream().map(s -> SessionDto.of(s, me.sessionId())).toList();
    }

    @Operation(summary = "Sign out one of my other devices")
    @DeleteMapping("/me/sessions/{id}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void revokeMySession(@PathVariable long id) {
        CurrentUser me = CurrentUserHolder.require();
        Session s = sessions.require(id);
        if (!s.getUserId().equals(me.id())) {
            throw ApiException.notFound("SESSION_NOT_FOUND", "Session not found.");
        }
        sessions.revoke(s, "SIGNED_OUT_BY_USER");
    }

    @Operation(summary = "Manager approves one action at the till; returns a single-use token")
    @PostMapping("/override")
    public OverrideTokenDto override(@Valid @RequestBody OverrideRequest req) {
        return overrides.approve(req);
    }
}
