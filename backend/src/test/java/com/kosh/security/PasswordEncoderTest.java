package com.kosh.security;

import org.junit.jupiter.api.Test;
import org.springframework.security.crypto.password.PasswordEncoder;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** Plain unit test: no Spring context, just the bean method, so it runs in milliseconds. */
class PasswordEncoderTest {

    private final PasswordEncoder encoder = new SecurityConfig().passwordEncoder();

    @Test
    void hashIsNotThePlainPasswordAndFitsTheColumn() {
        String hash = encoder.encode("correct-horse-42");

        assertNotEquals("correct-horse-42", hash);
        assertFalse(hash.contains("correct-horse-42"));
        assertTrue(hash.startsWith("$2"));   // BCrypt marker
        assertEquals(60, hash.length());     // fits password_hash VARCHAR(100)
    }

    @Test
    void matchesAcceptsRightPasswordAndRejectsWrongOne() {
        String hash = encoder.encode("correct-horse-42");

        assertTrue(encoder.matches("correct-horse-42", hash));
        assertFalse(encoder.matches("correct-horse-43", hash));
    }
}
