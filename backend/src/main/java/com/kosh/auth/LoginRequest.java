package com.kosh.auth;

import jakarta.validation.constraints.NotBlank;

/** No @Email or @Size here: login only needs to answer "right or wrong", not explain the rules. */
public record LoginRequest(@NotBlank String email, @NotBlank String password) {

    public LoginRequest {
        email = email == null ? null : AuthService.normalizeEmail(email);
    }

    @Override
    public String toString() {
        return "LoginRequest[email=" + email + ", password=***]";
    }
}
