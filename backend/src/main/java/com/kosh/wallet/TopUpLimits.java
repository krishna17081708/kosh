package com.kosh.wallet;

import org.springframework.boot.context.properties.ConfigurationProperties;

import java.math.BigDecimal;

/**
 * kosh.topup.* from application.yml (PLAN D17), bound once at startup into an immutable record.
 * Configurable, so limits can change without a code change; the defaults live in application.yml.
 */
@ConfigurationProperties(prefix = "kosh.topup")
public record TopUpLimits(BigDecimal maxPerTopUp, BigDecimal maxPerDay) {
}
