package com.pos.common.security;

import io.jsonwebtoken.JwtParser;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.http.HttpStatus;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.config.http.SessionCreationPolicy;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.security.web.SecurityFilterChain;
import org.springframework.security.web.authentication.UsernamePasswordAuthenticationFilter;

/**
 * Stateless JWT security. Only sign-in, token refresh, sign-out, the public key,
 * health and API docs are open; everything else needs a valid access token, and
 * each controller method then checks its own permission (@RequirePermission).
 */
@Configuration
public class SecurityConfig {

    @Bean
    PasswordEncoder passwordEncoder() {
        return new BCryptPasswordEncoder(12);
    }

    @Bean
    SecurityFilterChain securityFilterChain(HttpSecurity http, JwtParser jwtParser) throws Exception {
        http
                // No cookies carry the access token; the refresh cookie is SameSite=Strict.
                .csrf(c -> c.disable())
                .sessionManagement(s -> s.sessionCreationPolicy(SessionCreationPolicy.STATELESS))
                .formLogin(f -> f.disable())
                .httpBasic(b -> b.disable())
                .logout(l -> l.disable())
                .authorizeHttpRequests(a -> a
                        .requestMatchers("/auth/login", "/auth/refresh", "/auth/logout",
                                "/.well-known/jwks.json", "/actuator/health/**", "/actuator/info",
                                "/v3/api-docs", "/v3/api-docs/**", "/swagger-ui.html", "/swagger-ui/**",
                                "/error")
                        .permitAll()
                        .anyRequest().authenticated())
                .exceptionHandling(e -> e
                        .authenticationEntryPoint((req, res, ex) -> JwtAuthenticationFilter.writeProblem(
                                res, req, HttpStatus.UNAUTHORIZED, "UNAUTHENTICATED", "Please sign in."))
                        .accessDeniedHandler((req, res, ex) -> JwtAuthenticationFilter.writeProblem(
                                res, req, HttpStatus.FORBIDDEN, "PERMISSION_DENIED",
                                "You don't have permission to do this.")))
                .headers(h -> h.frameOptions(f -> f.deny()))
                .addFilterBefore(new JwtAuthenticationFilter(jwtParser), UsernamePasswordAuthenticationFilter.class);
        return http.build();
    }
}
