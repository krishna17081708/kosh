package com.kosh.auth;

import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

/**
 * What the client may send to register. A separate DTO (not the User entity) so a client can never
 * set fields like role or id: they simply don't exist here ("mass assignment" protection).
 * Limits mirror the columns in V1 so bad input fails as a 400, not as a database error.
 */
public record RegisterRequest(
        @NotBlank @Size(max = 100) String fullName,
        @NotBlank @Email @Size(max = 255) String email,
        // BCrypt only reads the first 72 bytes; longer input is rejected (see AuthService for multi-byte chars).
        @NotBlank @Size(min = 8, max = 72) String password) {

    /**
     * Compact constructor: runs when Jackson builds the record, i.e. BEFORE @Valid checks the fields.
     * So " Asha@Example.com " is validated (and stored) as "asha@example.com". Password is never trimmed.
     */
    public RegisterRequest {
        fullName = fullName == null ? null : fullName.trim();
        email = email == null ? null : AuthService.normalizeEmail(email);
    }

    /** Never let the password appear in logs if someone prints the request. */
    @Override
    public String toString() {
        return "RegisterRequest[fullName=" + fullName + ", email=" + email + ", password=***]";
    }
}
