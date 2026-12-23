package com.kosh.config;

import com.kosh.auth.AuthenticatedUser;
import com.kosh.auth.JwtService;
import com.kosh.user.Role;
import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.HttpHeaders;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.core.context.SecurityContext;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.security.oauth2.jwt.JwtException;
import org.springframework.web.filter.OncePerRequestFilter;

import java.io.IOException;
import java.util.List;

/**
 * Turns "Authorization: Bearer <jwt>" into an authenticated user for this one request.
 * Deliberately NOT a @Component: Spring Boot registers every Filter bean with the servlet container
 * too, so it would run a second time outside the security chain. SecurityConfig creates it instead.
 */
public class JwtAuthFilter extends OncePerRequestFilter {

    private static final Logger log = LoggerFactory.getLogger(JwtAuthFilter.class);
    private static final String BEARER = "Bearer ";

    private final JwtService jwtService;

    public JwtAuthFilter(JwtService jwtService) {
        this.jwtService = jwtService;
    }

    @Override
    protected void doFilterInternal(HttpServletRequest request, HttpServletResponse response, FilterChain chain)
            throws ServletException, IOException {
        String header = request.getHeader(HttpHeaders.AUTHORIZATION);
        if (header != null && header.startsWith(BEARER)) {
            try {
                // 1. Verify FIRST (signature, alg, issuer, expiry). Nothing from an unverified token is trusted.
                Jwt jwt = jwtService.verify(header.substring(BEARER.length()));
                AuthenticatedUser user = toUser(jwt);
                // 2. The 3-argument factory marks the token as authenticated. "ROLE_" + role is what hasRole() checks.
                var authentication = UsernamePasswordAuthenticationToken.authenticated(
                        user, null, List.of(new SimpleGrantedAuthority("ROLE_" + user.role().name())));
                SecurityContext context = SecurityContextHolder.createEmptyContext();
                context.setAuthentication(authentication);
                SecurityContextHolder.setContext(context);
            } catch (JwtException | IllegalArgumentException e) {
                // Bad token: stay anonymous. The authorization rules then answer 401 via the entry point.
                // We don't write the response here, so there is exactly one place that formats 401s.
                log.debug("Rejected JWT: {}", e.getMessage());
                SecurityContextHolder.clearContext();
            }
        }
        // Always continue: public endpoints must work without a token.
        chain.doFilter(request, response);
    }

    private static AuthenticatedUser toUser(Jwt jwt) {
        String role = jwt.getClaimAsString("role");
        if (jwt.getSubject() == null || role == null) {
            throw new JwtException("Token is missing sub or role");
        }
        return new AuthenticatedUser(Long.valueOf(jwt.getSubject()), Role.valueOf(role));
    }
}
