package com.kosh.fraud;

import org.springframework.stereotype.Component;

import java.math.BigDecimal;
import java.time.Duration;
import java.util.Optional;

/**
 * The seven rules of PLAN §7, one small class each, grouped in one file because each is a few lines.
 * Trigger values (₹20,000, 10 minutes, ...) are constants here, points are in application.yml (see FraudRule).
 *
 * Money comparisons never divide: "amount > 5 × average" is written "amount × count > 5 × total", and
 * "amount > 90% of balance" is "amount × 10 > balance × 9". Division would need a scale and a rounding mode,
 * and a rounded average can flip a comparison right at the boundary.
 */
public final class FraudRules {

    private FraudRules() {
    }

    private static boolean above(BigDecimal amount, String rupees) {
        return amount.compareTo(new BigDecimal(rupees)) > 0;
    }

    @Component
    public static class LargeAmount implements FraudRule {
        static final int MIN_HISTORY = 3;

        public String name() { return "LARGE_AMOUNT"; }

        public Optional<String> evaluate(FraudContext c) {
            if (c.completedCount() < MIN_HISTORY) {
                // Too little history for an average to mean anything: fall back to a fixed amount.
                return above(c.amount(), "20000.00")
                        ? Optional.of("Amount over ₹20,000 with fewer than 3 completed transfers") : Optional.empty();
            }
            BigDecimal lhs = c.amount().multiply(BigDecimal.valueOf(c.completedCount()));
            BigDecimal rhs = c.completedTotal().multiply(BigDecimal.valueOf(5));
            return lhs.compareTo(rhs) > 0
                    ? Optional.of("Amount over 5 × average of " + c.completedCount() + " completed transfers")
                    : Optional.empty();
        }
    }

    @Component
    public static class HighVelocity implements FraudRule {
        public String name() { return "HIGH_VELOCITY"; }

        public Optional<String> evaluate(FraudContext c) {
            return c.attemptsLast10Minutes() > 5
                    ? Optional.of(c.attemptsLast10Minutes() + " attempts in the last 10 minutes") : Optional.empty();
        }
    }

    @Component
    public static class NewRecipientLarge implements FraudRule {
        public String name() { return "NEW_RECIPIENT_LARGE"; }

        public Optional<String> evaluate(FraudContext c) {
            return !c.sentToRecipientBefore() && above(c.amount(), "10000.00")
                    ? Optional.of("First transfer to this recipient, over ₹10,000") : Optional.empty();
        }
    }

    @Component
    public static class NewAccount implements FraudRule {
        public String name() { return "NEW_ACCOUNT"; }

        public Optional<String> evaluate(FraudContext c) {
            boolean young = Duration.between(c.senderAccountCreatedAt(), c.now()).compareTo(Duration.ofHours(24)) < 0;
            return young && above(c.amount(), "5000.00")
                    ? Optional.of("Account under 24 hours old, amount over ₹5,000") : Optional.empty();
        }
    }

    @Component
    public static class OddHours implements FraudRule {
        public String name() { return "ODD_HOURS"; }

        public Optional<String> evaluate(FraudContext c) {
            int hour = c.now().getHour();   // Kolkata hour, because `now` is a Kolkata ZonedDateTime (D11)
            return hour >= 1 && hour < 5    // [01:00, 05:00): 05:00 itself is no longer odd
                    ? Optional.of("Sent at " + c.now().toLocalTime().withNano(0) + " Asia/Kolkata") : Optional.empty();
        }
    }

    @Component
    public static class FanOut implements FraudRule {
        public String name() { return "FAN_OUT"; }

        public Optional<String> evaluate(FraudContext c) {
            return c.recipientsLastHour() >= 5
                    ? Optional.of(c.recipientsLastHour() + " distinct recipients in the last hour") : Optional.empty();
        }
    }

    @Component
    public static class BalanceDrain implements FraudRule {
        public String name() { return "BALANCE_DRAIN"; }

        public Optional<String> evaluate(FraudContext c) {
            boolean over90Percent = c.amount().multiply(BigDecimal.TEN)
                    .compareTo(c.senderBalance().multiply(BigDecimal.valueOf(9))) > 0;
            return over90Percent && above(c.amount(), "1000.00")
                    ? Optional.of("Amount over 90% of the balance") : Optional.empty();
        }
    }
}
