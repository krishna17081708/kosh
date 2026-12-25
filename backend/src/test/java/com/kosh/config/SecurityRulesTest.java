package com.kosh.config;

import com.kosh.TestcontainersConfig;
import org.springframework.context.annotation.Import;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.security.test.context.support.WithMockUser;
import org.springframework.test.web.servlet.MockMvc;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * Proves the URL rules in SecurityConfig before any controller exists.
 * MockMvc sends requests through the real filter chain without starting Tomcat.
 */
@Import(TestcontainersConfig.class) // throwaway MySQL in Docker
@SpringBootTest
@AutoConfigureMockMvc
class SecurityRulesTest {

    @Autowired
    private MockMvc mockMvc;

    @Test
    void protectedEndpointWithoutTokenIs401() throws Exception {
        mockMvc.perform(get("/api/me"))
                .andExpect(status().isUnauthorized());
    }

    @Test
    void adminEndpointWithoutTokenIs401() throws Exception {
        mockMvc.perform(get("/api/admin/users"))
                .andExpect(status().isUnauthorized());
    }

    @Test
    @WithMockUser(roles = "USER") // pretend a USER is already authenticated; no JWT needed for this test
    void adminEndpointAsNormalUserIs403() throws Exception {
        // No admin controller exists yet: authorization runs in the filter chain, BEFORE Spring MVC
        // looks for a controller, so the request is refused without ever reaching the 404 stage.
        mockMvc.perform(get("/api/admin/users"))
                .andExpect(status().isForbidden());
    }

    @Test
    void publicAuthPathPassesSecurity() throws Exception {
        // No controller exists yet, so getting past security means a 404, not a 401.
        mockMvc.perform(get("/api/auth/does-not-exist"))
                .andExpect(status().isNotFound());
    }
}
