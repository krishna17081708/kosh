package com.kosh.fraud;

import org.junit.jupiter.api.Test;
import org.springframework.boot.context.properties.bind.Binder;
import org.springframework.boot.context.properties.source.ConfigurationPropertySources;
import org.springframework.boot.env.YamlPropertySourceLoader;
import org.springframework.core.io.ClassPathResource;

import java.io.IOException;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;
import java.time.ZoneId;
import java.time.ZonedDateTime;
import java.util.ArrayList;
import java.util.EnumMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Random;
import java.util.TreeMap;
import java.util.function.Function;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * PLAN §7 "Evaluation": runs the REAL seven rules with the REAL configured points and thresholds over labelled synthetic
 * transfers, then reports detection rate (recall), false-positive rate and per-rule hits.
 *
 * What this proves, and what it doesn't: the scenarios were written by the same people who wrote the rules, so they
 * share the rules' assumptions. The report shows how the engine BEHAVES on the patterns we imagined (including the
 * ones we know it misses); it is not evidence of real-world accuracy. That needs labelled production data.
 *
 * Plain JUnit, no Spring context and no database: the engine is a pure function of a FraudContext, so 4,000 transfers
 * run in well under a second. A fixed seed makes every run produce the same report.
 */
class FraudSimulationTest {

    private static final long SEED = 20261225L;
    private static final ZoneId KOLKATA = ZoneId.of("Asia/Kolkata");
    private static final ZonedDateTime DAY = ZonedDateTime.of(2026, 12, 25, 0, 0, 0, 0, KOLKATA);
    private static final Path REPORT = Path.of("target", "fraud-simulation-report.md");

    /** One kind of transfer, with its ground-truth label and a generator. `label` is what the engine should NOT know. */
    record Scenario(String name, boolean fraud, int count, String story, Function<Random, FraudContext> generate) {
    }

    /** Per scenario: how many got each decision. */
    record Outcome(Scenario scenario, Map<FraudDecision, Integer> decisions) {
        int flagged() { return decisions.get(FraudDecision.REVIEW) + decisions.get(FraudDecision.BLOCK); }
    }

    // ---- the scenarios --------------------------------------------------------------------------------------

    static List<Scenario> scenarios() {
        return List.of(
                // Legitimate
                new Scenario("Everyday payment", false, 2000,
                        "established account, amount near its usual, mostly known recipients, daytime",
                        r -> {
                            long count = between(r, 5, 200);
                            BigDecimal avg = rupees(r, 200, 5_000);
                            BigDecimal amount = max(scale(avg, r, 0.2, 2.5), new BigDecimal("10.00"));
                            return context(amount, at(r, 7, 23), scale(amount, r, 2, 20), daysOld(r, 30, 1000),
                                    count, total(avg, count), between(r, 0, 2), between(r, 1, 2), r.nextDouble() < 0.75);
                        }),
                new Scenario("Big one-off purchase", false, 300,
                        "established account pays a new merchant ₹12,000–₹45,000, far above its usual",
                        r -> {
                            long count = between(r, 10, 100);
                            BigDecimal avg = rupees(r, 500, 3_000);
                            BigDecimal amount = rupees(r, 12_000, 45_000);
                            return context(amount, at(r, 9, 21), scale(amount, r, 1.2, 4), daysOld(r, 60, 1000),
                                    count, total(avg, count), between(r, 0, 1), 1, false);
                        }),
                new Scenario("Bill splitting", false, 200,
                        "pays 5–7 friends ₹200–₹2,000 within the hour",
                        r -> {
                            long count = between(r, 10, 150);
                            BigDecimal avg = rupees(r, 300, 2_000);
                            BigDecimal amount = rupees(r, 200, 2_000);
                            long burst = between(r, 5, 7);
                            return context(amount, at(r, 12, 23), scale(amount, r, 5, 30), daysOld(r, 30, 1000),
                                    count, total(avg, count), burst - 1, burst, r.nextDouble() < 0.6);
                        }),
                new Scenario("New user, first payment", false, 300,
                        "account under 24 h, tops up then pays ₹200–₹8,000 to someone new",
                        r -> {
                            BigDecimal amount = rupees(r, 200, 8_000);
                            return context(amount, at(r, 8, 22), scale(amount, r, 1.0, 3.0), minutesOld(r, 5, 20 * 60),
                                    0, BigDecimal.ZERO, 0, 1, false);
                        }),
                new Scenario("Night owl", false, 200,
                        "ordinary small payment to a known recipient between 01:00 and 05:00",
                        r -> {
                            long count = between(r, 5, 200);
                            BigDecimal avg = rupees(r, 200, 3_000);
                            BigDecimal amount = max(scale(avg, r, 0.2, 2.0), new BigDecimal("10.00"));
                            return context(amount, at(r, 1, 4), scale(amount, r, 3, 20), daysOld(r, 30, 1000),
                                    count, total(avg, count), between(r, 0, 1), 1, true);
                        }),
                // Fraud
                new Scenario("Account takeover cash-out", true, 300,
                        "stolen established account sends 80–100% of a ₹15,000–₹60,000 balance to a new recipient",
                        r -> {
                            long count = between(r, 10, 100);
                            BigDecimal avg = rupees(r, 500, 3_000);
                            BigDecimal balance = rupees(r, 15_000, 60_000);
                            BigDecimal amount = scale(balance, r, 0.8, 1.0);
                            ZonedDateTime now = r.nextDouble() < 0.4 ? at(r, 1, 4) : at(r, 8, 23);
                            return context(amount, now, balance, daysOld(r, 60, 1000), count, total(avg, count),
                                    between(r, 0, 2), 1, false);
                        }),
                new Scenario("Mule fan-out", true, 300,
                        "young account forwards ₹2,000–₹9,000 to 5–10 accounts within the hour",
                        r -> {
                            long count = between(r, 0, 5);
                            BigDecimal avg = rupees(r, 1_000, 5_000);
                            BigDecimal amount = rupees(r, 2_000, 9_000);
                            long burst = between(r, 5, 10);
                            return context(amount, at(r, 0, 23), scale(amount, r, 1.2, 3), daysOld(r, 1, 30),
                                    count, total(avg, count), between(r, 4, 10), burst, false);
                        }),
                new Scenario("New-account cash-out", true, 300,
                        "account under 24 h, funded with stolen money, sends ₹6,000–₹50,000 out at once",
                        r -> {
                            BigDecimal amount = rupees(r, 6_000, 50_000);
                            return context(amount, at(r, 0, 23), scale(amount, r, 1.0, 1.05), minutesOld(r, 10, 20 * 60),
                                    0, BigDecimal.ZERO, between(r, 0, 2), 1, false);
                        }),
                new Scenario("Low-and-slow takeover", true, 300,
                        "stolen account drains in chunks of ₹3,000–₹9,500, daytime, normal pace: built to stay under every rule",
                        r -> {
                            long count = between(r, 20, 100);
                            BigDecimal avg = rupees(r, 2_000, 5_000);
                            BigDecimal amount = rupees(r, 3_000, 9_500);
                            return context(amount, at(r, 9, 20), rupees(r, 50_000, 200_000), daysOld(r, 90, 1000),
                                    count, total(avg, count), between(r, 0, 2), between(r, 1, 2), false);
                        }));
    }

    // ---- the run --------------------------------------------------------------------------------------------

    @Test
    void simulationReport() throws IOException {
        FraudProperties config = configuredFraudProperties();
        FraudEngine engine = new FraudEngine(realRules(), config);

        List<Outcome> outcomes = new ArrayList<>();
        Map<String, int[]> ruleHits = new TreeMap<>(); // rule → {hits on legit, hits on fraud}
        Random random = new Random(SEED);
        for (Scenario s : scenarios()) {
            Map<FraudDecision, Integer> decisions = new EnumMap<>(FraudDecision.class);
            for (FraudDecision d : FraudDecision.values()) decisions.put(d, 0);
            for (int i = 0; i < s.count(); i++) {
                var result = engine.evaluate(s.generate().apply(random));
                decisions.merge(result.decision(), 1, Integer::sum);
                for (TriggeredRule t : result.triggeredRules()) {
                    ruleHits.computeIfAbsent(t.rule(), k -> new int[2])[s.fraud() ? 1 : 0]++;
                }
            }
            outcomes.add(new Outcome(s, decisions));
        }

        String report = report(config, outcomes, ruleHits);
        Files.createDirectories(REPORT.getParent());
        Files.writeString(REPORT, report);
        System.out.println(report);

        // Behaviour guards, set BEFORE the first run (not tuned to the result). They catch a rule or points change that
        // stops catching the obvious cash-outs, or starts flagging ordinary payments.
        Outcome takeover = find(outcomes, "Account takeover cash-out");
        Outcome everyday = find(outcomes, "Everyday payment");
        assertTrue(rate(takeover.flagged(), takeover.scenario().count()) >= 0.90,
                "account-takeover cash-outs must be flagged at least 90% of the time");
        assertTrue(rate(everyday.flagged(), everyday.scenario().count()) <= 0.05,
                "everyday payments must be flagged at most 5% of the time");
    }

    @Test
    void sameSeedSameReport() {
        // Deterministic generation: the numbers quoted in the README must be reproducible by anyone.
        Random a = new Random(SEED);
        Random b = new Random(SEED);
        for (Scenario s : scenarios()) {
            assertEquals(s.generate().apply(a), s.generate().apply(b), s.name());
        }
    }

    // ---- metrics and report ---------------------------------------------------------------------------------

    private static String report(FraudProperties config, List<Outcome> outcomes, Map<String, int[]> ruleHits) {
        int tp = 0, fn = 0, fp = 0, tn = 0;
        for (Outcome o : outcomes) {
            int flagged = o.flagged();
            int passed = o.scenario().count() - flagged;
            if (o.scenario().fraud()) { tp += flagged; fn += passed; } else { fp += flagged; tn += passed; }
        }
        double recall = rate(tp, tp + fn);
        double fpr = rate(fp, fp + tn);

        StringBuilder md = new StringBuilder();
        md.append("# Fraud simulation report\n\n");
        md.append("Generated by `FraudSimulationTest` (seed ").append(SEED).append("). Real rules, configured points ")
                .append(config.points()).append(", REVIEW at ").append(config.reviewAt()).append(", BLOCK at ")
                .append(config.blockAt()).append(".\n");
        md.append("\"Flagged\" = REVIEW or BLOCK. Synthetic data written alongside the rules: it shows behaviour, not ")
                .append("real-world accuracy.\n\n");

        md.append("## Overall\n\n");
        md.append("| | Flagged | Allowed |\n|---|---:|---:|\n");
        md.append("| Fraud (").append(tp + fn).append(") | ").append(tp).append(" (true positives) | ").append(fn)
                .append(" (missed) |\n");
        md.append("| Legitimate (").append(fp + tn).append(") | ").append(fp).append(" (false positives) | ").append(tn)
                .append(" |\n\n");
        md.append("- Detection rate (recall): **").append(pct(recall)).append("**\n");
        md.append("- False-positive rate: **").append(pct(fpr)).append("**\n");
        md.append("- Precision depends on how common fraud is, so it is not quoted for this artificial mix (")
                .append(pct(rate(tp + fn, tp + fn + fp + tn))).append(" fraud). If 0.5% of real transfers were fraud, ")
                .append("these rates would give a precision of ").append(pct(precisionAt(recall, fpr, 0.005)))
                .append(": that share of flagged transfers would actually be fraud.\n\n");

        md.append("## By scenario\n\n");
        md.append("| Scenario | Truth | n | Allowed | Review | Blocked | Flagged |\n|---|---|---:|---:|---:|---:|---:|\n");
        for (Outcome o : outcomes) {
            Scenario s = o.scenario();
            md.append("| ").append(s.name()).append(" | ").append(s.fraud() ? "fraud" : "legit").append(" | ")
                    .append(s.count()).append(" | ").append(o.decisions().get(FraudDecision.ALLOW)).append(" | ")
                    .append(o.decisions().get(FraudDecision.REVIEW)).append(" | ")
                    .append(o.decisions().get(FraudDecision.BLOCK)).append(" | ")
                    .append(pct(rate(o.flagged(), s.count()))).append(" |\n");
        }
        md.append("\nScenarios:\n");
        for (Outcome o : outcomes) md.append("- **").append(o.scenario().name()).append("**: ").append(o.scenario().story()).append("\n");

        md.append("\n## Rule hits\n\n| Rule | On legit | On fraud |\n|---|---:|---:|\n");
        Map<String, Integer> points = new LinkedHashMap<>(config.points());
        for (String rule : points.keySet()) {
            int[] h = ruleHits.getOrDefault(rule, new int[2]);
            md.append("| ").append(rule).append(" (").append(points.get(rule)).append(") | ").append(h[0]).append(" | ")
                    .append(h[1]).append(" |\n");
        }
        return md.toString();
    }

    /** Bayes: of all flagged transfers, the share that is fraud, if fraud makes up `baseRate` of traffic. */
    private static double precisionAt(double recall, double fpr, double baseRate) {
        double flaggedFraud = recall * baseRate;
        double flaggedLegit = fpr * (1 - baseRate);
        return flaggedFraud + flaggedLegit == 0 ? 0 : flaggedFraud / (flaggedFraud + flaggedLegit);
    }

    private static double rate(int part, int whole) { return whole == 0 ? 0 : (double) part / whole; }

    private static String pct(double x) { return String.format(java.util.Locale.ROOT, "%.1f%%", 100 * x); }

    private static Outcome find(List<Outcome> outcomes, String name) {
        return outcomes.stream().filter(o -> o.scenario().name().equals(name)).findFirst().orElseThrow();
    }

    // ---- wiring: the real rules and the real configuration ---------------------------------------------------

    private static List<FraudRule> realRules() {
        return List.of(new FraudRules.LargeAmount(), new FraudRules.HighVelocity(), new FraudRules.NewRecipientLarge(),
                new FraudRules.NewAccount(), new FraudRules.OddHours(), new FraudRules.FanOut(),
                new FraudRules.BalanceDrain());
    }

    /**
     * Binds kosh.fraud from the real application.yml with Spring Boot's own Binder (same rules as at startup, including
     * the "[...]" map keys), without starting a context. Change the points in application.yml and this report follows.
     */
    private static FraudProperties configuredFraudProperties() throws IOException {
        var sources = new YamlPropertySourceLoader().load("application.yml", new ClassPathResource("application.yml"));
        return new Binder(ConfigurationPropertySources.from(sources)).bind("kosh.fraud", FraudProperties.class)
                .orElseThrow(() -> new IllegalStateException("kosh.fraud missing from application.yml"));
    }

    // ---- generators (money stays BigDecimal with 2 decimals, like the real system) --------------------------

    private static FraudContext context(BigDecimal amount, ZonedDateTime now, BigDecimal balance, Duration age,
                                        long completedCount, BigDecimal completedTotal, long attempts10Min,
                                        long recipientsHour, boolean knownRecipient) {
        return new FraudContext(amount, now, max(balance, amount), now.minus(age), completedCount, completedTotal,
                attempts10Min, recipientsHour, knownRecipient);
    }

    private static long between(Random r, long min, long max) { return min + r.nextLong(max - min + 1); }

    /** Uniform whole paise in [min, max] rupees. */
    private static BigDecimal rupees(Random r, long min, long max) {
        return BigDecimal.valueOf(between(r, min * 100, max * 100), 2);
    }

    /** value × a factor in [lo, hi], rounded to paise. */
    private static BigDecimal scale(BigDecimal value, Random r, double lo, double hi) {
        double factor = lo + r.nextDouble() * (hi - lo);
        return value.multiply(BigDecimal.valueOf(factor)).setScale(2, RoundingMode.HALF_UP);
    }

    private static BigDecimal total(BigDecimal average, long count) { return average.multiply(BigDecimal.valueOf(count)); }

    private static BigDecimal max(BigDecimal a, BigDecimal b) { return a.compareTo(b) >= 0 ? a : b; }

    /** A time on 25 Dec in Kolkata, hour in [fromHour, toHour]. */
    private static ZonedDateTime at(Random r, int fromHour, int toHour) {
        return DAY.withHour((int) between(r, fromHour, toHour)).withMinute((int) between(r, 0, 59));
    }

    private static Duration daysOld(Random r, long min, long max) { return Duration.ofDays(between(r, min, max)); }

    private static Duration minutesOld(Random r, long min, long max) { return Duration.ofMinutes(between(r, min, max)); }
}
