package com.kosh.transfer;

import org.springframework.boot.context.properties.ConfigurationProperties;

import java.math.BigDecimal;

/** kosh.transfer.* (₹50,000 per transfer, ₹1,00,000 per Kolkata calendar day; confirmed 2026-12-25). */
@ConfigurationProperties(prefix = "kosh.transfer")
public record TransferLimits(BigDecimal maxPerTransfer, BigDecimal maxPerDay) {
}
