package com.kosh.auth;

import com.kosh.user.User;
import com.nimbusds.jose.jwk.source.ImmutableSecret;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.security.oauth2.jose.jws.MacAlgorithm;
import org.springframework.security.oauth2.jwt.JwsHeader;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.security.oauth2.jwt.JwtClaimsSet;
import org.springframework.security.oauth2.jwt.JwtDecoder;
import org.springframework.security.oauth2.jwt.JwtEncoder;
import org.springframework.security.oauth2.jwt.JwtEncoderParameters;
import org.springframework.security.oauth2.jwt.JwtException;
import org.springframework.security.oauth2.jwt.JwtValidators;
import org.springframework.security.oauth2.jwt.NimbusJwtDecoder;
import org.springframework.security.oauth2.jwt.NimbusJwtEncoder;
import org.springframework.stereotype.Service;

import javax.crypto.SecretKey;
import javax.crypto.spec.SecretKeySpec;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.Base64;

/**
 * Issues and verifies Kosh access tokens: HS256, 1 hour (PLAN §10).
 * Uses Nimbus (via Spring Security) instead of hand-written crypto: signature checks and
 * constant-time comparison are easy to get subtly wrong.
 */
@Service
public class JwtService {

    static final String ISSUER = "kosh";

    private final JwtEncoder encoder;
    private final JwtDecoder decoder;
    private final Duration expiry;
    private final Clock clock;

    public JwtService(@Value("${kosh.jwt.secret}") String base64Secret,
                      @Value("${kosh.jwt.expiry}") Duration expiry,
                      Clock clock) {
        byte[] keyBytes = Base64.getDecoder().decode(base64Secret.trim());
        if (keyBytes.length < 32) {
            // HS256 with a short key is brute-forceable offline from any one token. Refuse to start.
            throw new IllegalStateException("JWT_SECRET must be at least 32 random bytes (base64)");
        }
        SecretKey key = new SecretKeySpec(keyBytes, "HmacSHA256");

        this.encoder = new NimbusJwtEncoder(new ImmutableSecret<>(key));
        NimbusJwtDecoder nimbus = NimbusJwtDecoder.withSecretKey(key).macAlgorithm(MacAlgorithm.HS256).build();
        // Default validators check exp/nbf; we also insist the token was issued by Kosh.
        nimbus.setJwtValidator(JwtValidators.createDefaultWithIssuer(ISSUER));
        this.decoder = nimbus;
        this.expiry = expiry;
        this.clock = clock;
    }

    public String issue(User user) {
        Instant now = clock.instant();
        JwtClaimsSet claims = JwtClaimsSet.builder()
                .issuer(ISSUER)
                .subject(String.valueOf(user.getId())) // the id, not the email: emails can change, ids can't
                .claim("role", user.getRole().name())  // readable by anyone holding the token: no secrets here
                .issuedAt(now)
                .expiresAt(now.plus(expiry))
                .build();
        JwsHeader header = JwsHeader.with(MacAlgorithm.HS256).build();
        return encoder.encode(JwtEncoderParameters.from(header, claims)).getTokenValue();
    }

    /** Verifies signature, algorithm, issuer and expiry. Throws JwtException if any check fails. */
    public Jwt verify(String token) throws JwtException {
        return decoder.decode(token);
    }

    public Duration expiry() { return expiry; }
}
