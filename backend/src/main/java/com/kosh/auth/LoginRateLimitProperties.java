package com.kosh.auth;

import org.springframework.boot.context.properties.ConfigurationProperties;

import java.time.Duration;

/**
 * Security review finding #1. Failed logins allowed per window:
 * perEmailAndIp: one guesser at one account (tight); perIp: one guesser spraying many accounts (looser).
 */
@ConfigurationProperties(prefix = "kosh.auth.login-limit")
public record LoginRateLimitProperties(int perEmailAndIp, int perIp, Duration window) {

    public LoginRateLimitProperties {
        if (perEmailAndIp < 1 || perIp < 1 || window == null || window.isNegative() || window.isZero()) {
            throw new IllegalStateException("kosh.auth.login-limit needs positive per-email-and-ip, per-ip and window");
        }
    }
}
