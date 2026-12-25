package com.kosh;

import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.boot.testcontainers.service.connection.ServiceConnection;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Primary;
import org.testcontainers.mysql.MySQLContainer;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;

/**
 * Every Spring test runs against a throwaway MySQL in Docker instead of the local dev database:
 * no collisions with manual testing, no leftover rows, and the same MySQL version on every machine and in CI.
 *
 * @ServiceConnection: Spring Boot reads the container's JDBC URL, user and password and uses them for the
 * DataSource, overriding spring.datasource.* from application.yml / .env.
 *
 * The container is a static singleton: test classes with different Spring contexts (MockMvc vs no web)
 * share ONE container per test run instead of starting one each. Testcontainers' Ryuk sidecar removes it
 * when the JVM exits. Flyway migrates it from empty, so V1/V2 are exercised on every run too.
 */
@TestConfiguration(proxyBeanMethods = false)
public class TestcontainersConfig {

    private static final MySQLContainer MYSQL = new MySQLContainer("mysql:8.4");

    @Bean
    @ServiceConnection
    MySQLContainer mysql() {
        return MYSQL;
    }

    /**
     * Tests run at "today, ~12:00 Asia/Kolkata", whatever the real time is. Without this, ODD_HOURS (01:00–05:00)
     * would add 10 points to every transfer for anyone running the suite at night, and tests near a threshold
     * would flip between ALLOW and REVIEW: a flaky test. The clock still ticks (windows like "last 10 minutes" work)
     * and stays on the same Kolkata calendar day as the real time. @Primary wins over ClockConfig's clock.
     * ODD_HOURS itself is tested with explicit times in FraudRulesTest.
     */
    @Bean
    @Primary
    Clock testClock(@Value("${kosh.zone}") String zone) {
        Clock real = Clock.system(ZoneId.of(zone));
        Instant noonToday = LocalDate.now(real).atTime(12, 0).atZone(real.getZone()).toInstant();
        return Clock.offset(real, Duration.between(real.instant(), noonToday));
    }
}
