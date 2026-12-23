package com.kosh.auth;

import com.kosh.user.Role;

/**
 * Who is calling, as proven by a valid JWT. Stored as the "principal" in the SecurityContext;
 * controllers receive it with @AuthenticationPrincipal. Built from token claims only: no DB lookup.
 */
public record AuthenticatedUser(Long id, Role role) {
}
