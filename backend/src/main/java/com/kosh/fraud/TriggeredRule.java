package com.kosh.fraud;

/** One fraud rule that fired, stored inside fraud_assessments.triggered_rules (JSON). */
public record TriggeredRule(String rule, int points, String detail) {
}
