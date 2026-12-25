package com.kosh.fraud;

import org.junit.jupiter.api.Test;

import java.math.BigDecimal;
import java.time.ZoneId;
import java.time.ZonedDateTime;
import java.util.List;
import java.util.Map;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

class FraudEngineTest {

    private static final FraudContext ANY = new FraudContext(new BigDecimal("100.00"),
            ZonedDateTime.of(2026, 12, 25, 12, 0, 0, 0, ZoneId.of("Asia/Kolkata")), new BigDecimal("1000.00"),
            ZonedDateTime.of(2026, 1, 1, 0, 0, 0, 0, ZoneId.of("Asia/Kolkata")), 0, BigDecimal.ZERO, 0, 1, true);

    /** A test double: a rule that always or never fires, so the engine is tested apart from real rules. */
    private static FraudRule rule(String name, boolean fires) {
        return new FraudRule() {
            public String name() { return name; }
            public Optional<String> evaluate(FraudContext c) { return fires ? Optional.of("test") : Optional.empty(); }
        };
    }

    private static FraudEngine engine(List<FraudRule> rules, Map<String, Integer> points) {
        return new FraudEngine(rules, new FraudProperties(points, 40, 70));
    }

    @Test
    void scoreIsTheSumOfFiredRulesAndThresholdsAreInclusive() {
        var engine = engine(List.of(rule("A", true), rule("B", true), rule("C", false)), Map.of("A", 25, "B", 15, "C", 99));

        var result = engine.evaluate(ANY);

        assertEquals(40, result.score(), "C did not fire, so its 99 points don't count");
        assertEquals(FraudDecision.REVIEW, result.decision(), "40 is the first REVIEW score");
        assertEquals(List.of("A", "B"), result.triggeredRules().stream().map(TriggeredRule::rule).toList());
        assertEquals(FraudDecision.ALLOW, engine.decide(39));
        assertEquals(FraudDecision.REVIEW, engine.decide(69));
        assertEquals(FraudDecision.BLOCK, engine.decide(70));
    }

    @Test
    void refusesToStartWhenConfigAndRulesDisagree() {
        // A rule with no points would silently score 0; a points key with no rule is probably a typo.
        assertThrows(IllegalStateException.class, () -> engine(List.of(rule("A", true)), Map.of()));
        assertThrows(IllegalStateException.class, () -> engine(List.of(rule("A", true)), Map.of("A", 10, "TYPO", 5)));
        assertThrows(IllegalStateException.class,
                () -> new FraudEngine(List.of(rule("A", true)), new FraudProperties(Map.of("A", 10), 70, 40)));
    }

    @Test
    void largeTransferToANewRecipientFromAnEmptiedYoungAccountIsBlocked() {
        // The real seven rules with the real points: a typical account-takeover cash-out.
        var engine = new FraudEngine(List.of(new FraudRules.LargeAmount(), new FraudRules.HighVelocity(),
                new FraudRules.NewRecipientLarge(), new FraudRules.NewAccount(), new FraudRules.OddHours(),
                new FraudRules.FanOut(), new FraudRules.BalanceDrain()),
                new FraudProperties(Map.of("LARGE_AMOUNT", 35, "HIGH_VELOCITY", 30, "NEW_RECIPIENT_LARGE", 25,
                        "NEW_ACCOUNT", 20, "ODD_HOURS", 10, "FAN_OUT", 30, "BALANCE_DRAIN", 15), 40, 70));
        var now = ZonedDateTime.of(2026, 12, 25, 12, 0, 0, 0, ZoneId.of("Asia/Kolkata"));
        var cashOut = new FraudContext(new BigDecimal("25000.00"), now, new BigDecimal("26000.00"),
                now.minusDays(5), 0, BigDecimal.ZERO, 0, 1, false);

        var result = engine.evaluate(cashOut);

        // LARGE_AMOUNT 35 (no history, > ₹20,000) + NEW_RECIPIENT_LARGE 25 + BALANCE_DRAIN 15 = 75
        assertEquals(75, result.score());
        assertEquals(FraudDecision.BLOCK, result.decision());
    }
}
