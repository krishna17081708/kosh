package com.kosh.config;

import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.context.annotation.Configuration;
import org.springframework.scheduling.annotation.EnableScheduling;

/**
 * Turns @Scheduled methods on. Switchable, so tests can run with no background job touching the database at
 * unpredictable moments (the Maven test run sets kosh.scheduling.enabled=false); tests call the job directly.
 */
@Configuration
@EnableScheduling
@ConditionalOnProperty(name = "kosh.scheduling.enabled", havingValue = "true", matchIfMissing = true)
public class SchedulingConfig {
}
