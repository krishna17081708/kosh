package com.kosh;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;

/**
 * A real, ticking clock shifted to around noon today in the business zone, which a test can move forward.
 * Everything that asks the injected Clock (transfers, limits, fraud, expiry) sees the same shifted time.
 */
public final class TestClock extends Clock {

    private final ZoneId zone;
    private final Duration toNoon;              // fixed shift from the real time to ~12:00 today
    private volatile Duration advanced = Duration.ZERO; // volatile: concurrency tests read it from many threads

    private TestClock(ZoneId zone, Duration toNoon) {
        this.zone = zone;
        this.toNoon = toNoon;
    }

    public static TestClock atNoonToday(ZoneId zone) {
        Instant now = Instant.now();
        Instant noon = LocalDate.ofInstant(now, zone).atTime(12, 0).atZone(zone).toInstant();
        return new TestClock(zone, Duration.between(now, noon));
    }

    public void advance(Duration by) { advanced = advanced.plus(by); }

    public void reset() { advanced = Duration.ZERO; }

    @Override public Instant instant() { return Instant.now().plus(toNoon).plus(advanced); }
    @Override public ZoneId getZone() { return zone; }
    @Override public Clock withZone(ZoneId other) { throw new UnsupportedOperationException("Kosh uses one zone (D11)"); }
}
