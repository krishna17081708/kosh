package com.kosh.fraud;

import org.junit.jupiter.api.Test;

import java.math.BigDecimal;
import java.time.ZoneId;
import java.time.ZonedDateTime;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** Each rule at its boundary: just below does not fire, just above does. Plain JUnit, no Spring, no database. */
class FraudRulesTest {

    private static final ZoneId KOLKATA = ZoneId.of("Asia/Kolkata");
    private static final ZonedDateTime NOON = ZonedDateTime.of(2026, 12, 25, 12, 0, 0, 0, KOLKATA);

    /** A quiet, established sender: no rule fires. Each test changes only what its rule looks at. */
    private static FraudContext normal(String amount) {
        return new FraudContext(new BigDecimal(amount), NOON, new BigDecimal("100000.00"), NOON.minusDays(30),
                10, new BigDecimal("10000.00"), 0, 1, true);
    }

    private static boolean fires(FraudRule rule, FraudContext c) {
        return rule.evaluate(c).isPresent();
    }

    @Test
    void largeAmountUsesFiveTimesTheAverageOrAFixedAmountWithoutHistory() {
        var rule = new FraudRules.LargeAmount();
        // 10 completed transfers totalling ₹10,000 → average ₹1,000 → fires above ₹5,000.
        assertFalse(fires(rule, normal("5000.00")));
        assertTrue(fires(rule, normal("5000.01")));

        // 2 completed (< 3): the average is ignored, the fixed ₹20,000 applies.
        var fewHistory = new FraudContext(new BigDecimal("20000.00"), NOON, new BigDecimal("100000.00"),
                NOON.minusDays(30), 2, new BigDecimal("200.00"), 0, 1, true);
        assertFalse(fires(rule, fewHistory));
        assertTrue(fires(rule, withAmount(fewHistory, "20000.01")));
    }

    @Test
    void velocityAndFanOutCountAttemptsAndRecipients() {
        var velocity = new FraudRules.HighVelocity();
        var fanOut = new FraudRules.FanOut();
        assertFalse(fires(velocity, counts(5, 4)));   // "more than 5" attempts
        assertTrue(fires(velocity, counts(6, 4)));
        assertFalse(fires(fanOut, counts(0, 4)));     // "at least 5" recipients, this one included
        assertTrue(fires(fanOut, counts(0, 5)));
    }

    @Test
    void newRecipientLargeAndNewAccount() {
        var newRecipient = new FraudRules.NewRecipientLarge();
        var known = normal("10000.01");
        var unknown = new FraudContext(known.amount(), NOON, known.senderBalance(), NOON.minusDays(30),
                10, new BigDecimal("100000.00"), 0, 1, false);
        assertFalse(fires(newRecipient, known));
        assertFalse(fires(newRecipient, withAmount(unknown, "10000.00")));
        assertTrue(fires(newRecipient, unknown));

        var newAccount = new FraudRules.NewAccount();
        var young = new FraudContext(new BigDecimal("5000.01"), NOON, new BigDecimal("100000.00"),
                NOON.minusHours(23).minusMinutes(59), 0, BigDecimal.ZERO, 0, 1, true);
        assertTrue(fires(newAccount, young));
        assertFalse(fires(newAccount, withAmount(young, "5000.00")));
        assertFalse(fires(newAccount, new FraudContext(young.amount(), NOON, young.senderBalance(),
                NOON.minusHours(24), 0, BigDecimal.ZERO, 0, 1, true)), "exactly 24 h old is no longer new");
    }

    @Test
    void oddHoursIsOneToFiveInKolkataNotUtc() {
        var rule = new FraudRules.OddHours();
        assertFalse(fires(rule, at(0, 59)));
        assertTrue(fires(rule, at(1, 0)));
        assertTrue(fires(rule, at(4, 59)));
        assertFalse(fires(rule, at(5, 0)));
        // 21:00 UTC is 02:30 in Kolkata: must fire. A server-zone (UTC) clock would say 21:00 and miss it.
        assertTrue(fires(rule, contextAt(ZonedDateTime.of(2026, 12, 25, 21, 0, 0, 0, ZoneId.of("UTC"))
                .withZoneSameInstant(KOLKATA))));
    }

    @Test
    void balanceDrainNeedsOverNinetyPercentAndOverOneThousand() {
        var rule = new FraudRules.BalanceDrain();
        assertFalse(fires(rule, drain("9000.00", "10000.00")));  // exactly 90%
        assertTrue(fires(rule, drain("9000.01", "10000.00")));
        assertFalse(fires(rule, drain("1000.00", "1000.00")));   // 100%, but not over ₹1,000
        assertTrue(fires(rule, drain("1000.01", "1000.01")));
    }

    // --- small builders -------------------------------------------------------------------------------------

    private static FraudContext withAmount(FraudContext c, String amount) {
        return new FraudContext(new BigDecimal(amount), c.now(), c.senderBalance(), c.senderAccountCreatedAt(),
                c.completedCount(), c.completedTotal(), c.attemptsLast10Minutes(), c.recipientsLastHour(),
                c.sentToRecipientBefore());
    }

    private static FraudContext counts(long attempts, long recipients) {
        return new FraudContext(new BigDecimal("100.00"), NOON, new BigDecimal("100000.00"), NOON.minusDays(30),
                10, new BigDecimal("10000.00"), attempts, recipients, true);
    }

    private static FraudContext at(int hour, int minute) {
        return contextAt(NOON.withHour(hour).withMinute(minute));
    }

    private static FraudContext contextAt(ZonedDateTime now) {
        return new FraudContext(new BigDecimal("100.00"), now, new BigDecimal("100000.00"), now.minusDays(30),
                10, new BigDecimal("10000.00"), 0, 1, true);
    }

    private static FraudContext drain(String amount, String balance) {
        return new FraudContext(new BigDecimal(amount), NOON, new BigDecimal(balance), NOON.minusDays(30),
                10, new BigDecimal("100000.00"), 0, 1, true);
    }
}
