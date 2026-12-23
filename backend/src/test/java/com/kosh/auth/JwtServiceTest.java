package com.kosh.auth;

import com.kosh.user.Role;
import com.kosh.user.User;
import org.junit.jupiter.api.Test;
import org.springframework.security.oauth2.jwt.JwtException;
import org.springframework.test.util.ReflectionTestUtils;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.Base64;

import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.junit.jupiter.api.Assertions.assertThrows;

/** Unit test, no Spring: the two ways a token must be refused even though it "looks" valid. */
class JwtServiceTest {

    private static final String SECRET = Base64.getEncoder().encodeToString(new byte[48]); // test-only key

    private static User user() {
        User user = new User("Asha Rao", "asha@example.com", "hash", Role.USER, Instant.now());
        ReflectionTestUtils.setField(user, "id", 7L); // normally assigned by MySQL
        return user;
    }

    @Test
    void tamperedPayloadIsRejected() {
        JwtService jwt = new JwtService(SECRET, Duration.ofHours(1), Clock.systemUTC());
        String token = jwt.issue(user());
        assertDoesNotThrow(() -> jwt.verify(token));

        // Swap the payload for one claiming ADMIN, keep the original signature.
        String[] parts = token.split("\\.");
        String forgedPayload = Base64.getUrlEncoder().withoutPadding().encodeToString(
                "{\"iss\":\"kosh\",\"sub\":\"7\",\"role\":\"ADMIN\",\"exp\":9999999999}".getBytes());
        String forged = parts[0] + "." + forgedPayload + "." + parts[2];

        assertThrows(JwtException.class, () -> jwt.verify(forged));
    }

    @Test
    void expiredTokenIsRejected() {
        // Issue the token "2 hours ago": with a 1 h expiry it is already dead now.
        Clock twoHoursAgo = Clock.fixed(Instant.now().minus(Duration.ofHours(2)), ZoneOffset.UTC);
        String token = new JwtService(SECRET, Duration.ofHours(1), twoHoursAgo).issue(user());

        JwtService verifier = new JwtService(SECRET, Duration.ofHours(1), Clock.systemUTC());
        assertThrows(JwtException.class, () -> verifier.verify(token));
    }
}
