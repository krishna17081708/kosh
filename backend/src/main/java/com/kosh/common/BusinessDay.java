package com.kosh.common;

import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;

/** Calendar-day windows in the business zone (PLAN D10, D11). Shared by top-up and transfer limits. */
public final class BusinessDay {

    private BusinessDay() {
    }

    /**
     * [start of today, start of tomorrow) in the business zone, as UTC instants for queries.
     * At 00:30 in Kolkata it is still "yesterday" in UTC: using the server's UTC date would be wrong.
     */
    public static Instant[] window(Instant now, ZoneId zone) {
        LocalDate day = now.atZone(zone).toLocalDate();
        return new Instant[] {day.atStartOfDay(zone).toInstant(), day.plusDays(1).atStartOfDay(zone).toInstant()};
    }
}
