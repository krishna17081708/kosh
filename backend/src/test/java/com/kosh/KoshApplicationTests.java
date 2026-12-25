package com.kosh;

import org.springframework.context.annotation.Import;
import org.junit.jupiter.api.Test;
import org.springframework.boot.test.context.SpringBootTest;

/**
 * Starts the full Spring context without a web server: Flyway runs, then Hibernate validates
 * every entity against the real tables (ddl-auto=validate). A mapping mistake fails this test.
 * Runs against a throwaway MySQL container (TestcontainersConfig), migrated from empty by Flyway.
 */
@Import(TestcontainersConfig.class) // throwaway MySQL in Docker
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.NONE)
class KoshApplicationTests {

    @Test
    void contextLoadsAndEntitiesMatchSchema() {
    }
}
