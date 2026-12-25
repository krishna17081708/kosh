package com.kosh.fraud;

import org.springframework.boot.context.properties.ConfigurationProperties;

import java.time.Duration;

/** kosh.holds.*: a hold older than expireAfter is refunded by HoldExpiryJob (D12), which runs every checkEvery. */
@ConfigurationProperties(prefix = "kosh.holds")
public record HoldProperties(Duration expireAfter, Duration checkEvery, int batchSize) {
}
