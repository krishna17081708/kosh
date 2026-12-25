package com.kosh.fraud;

import org.springframework.boot.context.properties.ConfigurationProperties;

import java.util.Map;

/**
 * kosh.fraud.* (PLAN §7): points per rule and the two decision thresholds.
 * score < reviewAt → ALLOW; reviewAt ≤ score < blockAt → REVIEW; score ≥ blockAt → BLOCK.
 */
@ConfigurationProperties(prefix = "kosh.fraud")
public record FraudProperties(Map<String, Integer> points, int reviewAt, int blockAt) {
}
