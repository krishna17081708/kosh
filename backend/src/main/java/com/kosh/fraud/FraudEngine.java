package com.kosh.fraud;

import org.springframework.stereotype.Service;

import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.stream.Collectors;

/**
 * Runs every FraudRule bean, adds up the configured points, and turns the score into a decision (PLAN §7).
 * Deterministic: same context in, same result out. No I/O, so it is cheap to call inside the locked transaction.
 */
@Service
public class FraudEngine {

    private final List<FraudRule> rules;
    private final FraudProperties properties;

    /** Spring injects EVERY bean implementing FraudRule as this list: adding a rule needs no change here. */
    public FraudEngine(List<FraudRule> rules, FraudProperties properties) {
        this.rules = List.copyOf(rules);
        this.properties = properties;
        validate();
    }

    /**
     * Fail at startup, not on the first suspicious transfer: a rule without points would silently score 0,
     * and a typo in a points key would silently never be used.
     */
    private void validate() {
        Set<String> names = rules.stream().map(FraudRule::name).collect(Collectors.toSet());
        if (names.size() != rules.size()) {
            throw new IllegalStateException("Two fraud rules share a name: " + rules.stream().map(FraudRule::name).toList());
        }
        if (!names.equals(properties.points().keySet())) {
            throw new IllegalStateException("kosh.fraud.points must list exactly the rules " + names
                    + " but lists " + properties.points().keySet());
        }
        if (properties.points().values().stream().anyMatch(p -> p == null || p < 0)) {
            throw new IllegalStateException("Fraud rule points must be ≥ 0");
        }
        if (!(0 < properties.reviewAt() && properties.reviewAt() < properties.blockAt())) {
            throw new IllegalStateException("Need 0 < kosh.fraud.review-at < kosh.fraud.block-at");
        }
    }

    public FraudResult evaluate(FraudContext context) {
        List<TriggeredRule> triggered = new ArrayList<>();
        for (FraudRule rule : rules) {
            Optional<String> detail = rule.evaluate(context);
            detail.ifPresent(d -> triggered.add(new TriggeredRule(rule.name(), properties.points().get(rule.name()), d)));
        }
        int score = triggered.stream().mapToInt(TriggeredRule::points).sum();
        return new FraudResult(score, decide(score), triggered);
    }

    FraudDecision decide(int score) {
        if (score >= properties.blockAt()) return FraudDecision.BLOCK;
        if (score >= properties.reviewAt()) return FraudDecision.REVIEW;
        return FraudDecision.ALLOW;
    }

    /** The verdict for one transfer; stored as a FraudAssessment once the transaction row exists. */
    public record FraudResult(int score, FraudDecision decision, List<TriggeredRule> triggeredRules) {
        public FraudResult {
            triggeredRules = List.copyOf(triggeredRules);
        }
    }
}
