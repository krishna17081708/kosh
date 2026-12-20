package com.kosh;

import org.junit.jupiter.api.Test;
import org.springframework.boot.test.context.SpringBootTest;

/**
 * Starts the full Spring context without a web server: Flyway runs, then Hibernate validates
 * every entity against the real tables (ddl-auto=validate). A mapping mistake fails this test.
 * Uses the local MySQL from .env for now; switches to Testcontainers in milestone 4.
 */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.NONE)
class KoshApplicationTests {

    @Test
    void contextLoadsAndEntitiesMatchSchema() {
    }
}
