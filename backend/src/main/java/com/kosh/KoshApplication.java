package com.kosh;

import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.boot.context.properties.ConfigurationPropertiesScan;

/**
 * Entry point. {@code @SpringBootApplication} turns on component scanning for {@code com.kosh}
 * and its sub-packages, plus auto-configuration based on the libraries on the classpath.
 */
@SpringBootApplication
@ConfigurationPropertiesScan // binds @ConfigurationProperties records such as TopUpLimits
public class KoshApplication {

    public static void main(String[] args) {
        SpringApplication.run(KoshApplication.class, args);
    }
}
