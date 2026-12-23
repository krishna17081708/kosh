package com.kosh.auth;

/** OAuth2-style shape so any client knows how to use it: "Authorization: Bearer <accessToken>". */
public record TokenResponse(String accessToken, String tokenType, long expiresIn) {

    public static TokenResponse bearer(String token, long expiresInSeconds) {
        return new TokenResponse(token, "Bearer", expiresInSeconds);
    }
}
