package com.kosh.auth;

import com.kosh.TestcontainersConfig;
import org.springframework.context.annotation.Import;
import com.kosh.user.Role;
import com.kosh.user.User;
import com.kosh.user.UserRepository;
import com.kosh.TestData;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.transaction.annotation.Transactional;

import java.time.Instant;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/** Real tokens through the real filter chain: the milestone 2 "done when" criteria. */
@Import(TestcontainersConfig.class) // throwaway MySQL in Docker
@SpringBootTest
@AutoConfigureMockMvc
@Transactional
class AuthFlowTest {

    private final String email = TestData.uniqueEmail("asha"); // new instance per test method → new email
    @Autowired private MockMvc mockMvc;
    @Autowired private AuthService authService;
    @Autowired private JwtService jwtService;
    @Autowired private UserRepository users;

    private static String bearer(String token) {
        return "Bearer " + token;
    }

    @Test
    void meWithValidTokenReturnsProfileAndWalletButNoPassword() throws Exception {
        User user = authService.register(new RegisterRequest("Asha Rao", email, "correct-horse-42"));

        mockMvc.perform(get("/api/me").header("Authorization", bearer(jwtService.issue(user))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.id").value(user.getId()))
                .andExpect(jsonPath("$.email").value(email))
                .andExpect(jsonPath("$.wallet.balance").value(0.00))
                .andExpect(jsonPath("$.passwordHash").doesNotExist())
                .andExpect(jsonPath("$.password").doesNotExist());
    }

    @Test
    void missingOrGarbageTokenIs401WithErrorBody() throws Exception {
        mockMvc.perform(get("/api/me"))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.code").value("UNAUTHORIZED"));

        mockMvc.perform(get("/api/me").header("Authorization", bearer("not.a.jwt")))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.code").value("UNAUTHORIZED"))
                .andExpect(jsonPath("$.timestamp").exists());
    }

    @Test
    void adminRouteRejectsUserTokenWith403AndAcceptsAdminToken() throws Exception {
        User user = authService.register(new RegisterRequest("Asha Rao", email, "correct-horse-42"));
        User admin = users.save(new User("Kosh Admin", TestData.uniqueEmail("admin"), "unused-hash", Role.ADMIN, Instant.now()));

        mockMvc.perform(get("/api/admin/users").header("Authorization", bearer(jwtService.issue(user))))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value("FORBIDDEN"));

        // The same URL with an ADMIN token gets through security to the controller (milestone 6 built it;
        // before that, a 404 here was the proof).
        mockMvc.perform(get("/api/admin/users").header("Authorization", bearer(jwtService.issue(admin))))
                .andExpect(status().isOk());

        // Admins have no wallet (D15).
        mockMvc.perform(get("/api/me").header("Authorization", bearer(jwtService.issue(admin))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.role").value("ADMIN"))
                .andExpect(jsonPath("$.wallet").doesNotExist());
    }
}
