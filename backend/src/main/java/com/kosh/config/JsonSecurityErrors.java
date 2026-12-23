package com.kosh.config;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.springframework.http.MediaType;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.security.core.AuthenticationException;
import org.springframework.security.web.AuthenticationEntryPoint;
import org.springframework.security.web.access.AccessDeniedHandler;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.time.Clock;

/**
 * 401 and 403 are decided in the filter chain, before Spring MVC, so GlobalExceptionHandler never
 * sees them. This writes the same {code, message, timestamp} body for those two cases.
 * Codes/messages are fixed constants, so building the JSON by hand is safe (no user input inside).
 */
public class JsonSecurityErrors implements AuthenticationEntryPoint, AccessDeniedHandler {

    private final Clock clock;

    public JsonSecurityErrors(Clock clock) {
        this.clock = clock;
    }

    /** Not authenticated: no token, bad signature, expired... The client should log in again. */
    @Override
    public void commence(HttpServletRequest request, HttpServletResponse response, AuthenticationException e)
            throws IOException {
        write(response, HttpServletResponse.SC_UNAUTHORIZED, "UNAUTHORIZED", "Missing or invalid token");
    }

    /** Authenticated but not allowed (USER on /api/admin/**). Logging in again won't help. */
    @Override
    public void handle(HttpServletRequest request, HttpServletResponse response, AccessDeniedException e)
            throws IOException {
        write(response, HttpServletResponse.SC_FORBIDDEN, "FORBIDDEN", "You are not allowed to do this");
    }

    private void write(HttpServletResponse response, int status, String code, String message) throws IOException {
        response.setStatus(status);
        response.setContentType(MediaType.APPLICATION_JSON_VALUE);
        response.setCharacterEncoding(StandardCharsets.UTF_8.name());
        response.getWriter().write("{\"code\":\"%s\",\"message\":\"%s\",\"timestamp\":\"%s\"}"
                .formatted(code, message, clock.instant()));
    }
}
