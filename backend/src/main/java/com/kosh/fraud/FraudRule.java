package com.kosh.fraud;

import java.util.Optional;

/**
 * One fraud rule (PLAN §7). Open/closed: a new rule is a new @Component implementing this; the engine receives
 * every implementation as a List and never changes.
 *
 * A rule only answers "does it fire, and why". Its POINTS live in configuration (kosh.fraud.points.<name>), so
 * tuning the scoring needs no code change and the rule can't disagree with the config about its own weight.
 */
public interface FraudRule {

    /** Stable id: the config key and the "rule" value stored in triggered_rules JSON. Never rename casually. */
    String name();

    /** Empty if the rule does not fire; otherwise a short detail for ADMINS only (never shown to users, D18). */
    Optional<String> evaluate(FraudContext context);
}
