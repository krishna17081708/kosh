package com.kosh.config;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

import java.time.Clock;
import java.time.ZoneId;

/**
 * One injectable Clock for all time logic (PLAN D11). Code asks the Clock, never Instant.now(),
 * so tests can pass a fixed Clock and "today" is always the Asia/Kolkata day.
 */
@Configuration
public class ClockConfig {

    @Bean
    public Clock clock(@Value("${kosh.zone}") String zone) {
        return Clock.system(ZoneId.of(zone));
    }
}
