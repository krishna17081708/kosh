package com.kosh.auth;

import com.kosh.TestClock;
import com.kosh.TestData;
import com.kosh.TestcontainersConfig;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.annotation.Import;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.transaction.annotation.Transactional;

import java.time.Duration;
import java.util.concurrent.ThreadLocalRandom;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * Security review finding #1: failed logins are limited per (email + IP) and per IP (5 and 20 per 15 min).
 * The limiter is a singleton shared by every test class in this Spring context, so each test uses its own
 * random IPs and never touches 127.0.0.1, which the other login tests use.
 */
@Import(TestcontainersConfig.class)
@SpringBootTest
@AutoConfigureMockMvc
@Transactional
class LoginRateLimitTest {

    private static final String PASSWORD = "correct-horse-42";

    @Autowired private MockMvc mockMvc;
    @Autowired private AuthService authService;
    @Autowired private TestClock clock;

    @AfterEach
    void resetClock() {
        clock.reset();
    }

    private static String randomIp() {
        ThreadLocalRandom r = ThreadLocalRandom.current();
        return "10." + r.nextInt(256) + "." + r.nextInt(256) + "." + r.nextInt(1, 255);
    }

    private String registered() {
        String email = TestData.uniqueEmail("limit");
        authService.register(new RegisterRequest("Asha Rao", email, PASSWORD));
        return email;
    }

    private ResultActions login(String email, String password, String ip) throws Exception {
        return mockMvc.perform(post("/api/auth/login")
                .with(request -> { request.setRemoteAddr(ip); return request; })
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"email\":\"" + email + "\",\"password\":\"" + password + "\"}"));
    }

    @Test
    void fiveFailuresLockThatEmailFromThatIpOnlyUntilTheWindowEnds() throws Exception {
        String email = registered();
        String attacker = randomIp();
        for (int i = 0; i < 5; i++) {
            login(email, "wrong-password", attacker).andExpect(status().isUnauthorized());
        }
        // 6th attempt is refused before the password is checked: even the right password gets 429.
        login(email, PASSWORD, attacker).andExpect(status().isTooManyRequests())
                .andExpect(jsonPath("$.code").value("TOO_MANY_ATTEMPTS"));
        // The owner, on another IP, is not locked out by the attacker.
        login(email, PASSWORD, randomIp()).andExpect(status().isOk());

        clock.advance(Duration.ofMinutes(15));
        login(email, PASSWORD, attacker).andExpect(status().isOk());
    }

    @Test
    void aSuccessfulLoginClearsTheCountForThatEmailAndIp() throws Exception {
        String email = registered();
        String ip = randomIp();
        for (int i = 0; i < 4; i++) login(email, "typo", ip).andExpect(status().isUnauthorized());
        login(email, PASSWORD, ip).andExpect(status().isOk());
        for (int i = 0; i < 4; i++) login(email, "typo", ip).andExpect(status().isUnauthorized()); // not 429
    }

    @Test
    void oneIpSprayingManyAccountsIsStoppedAfter20Failures() throws Exception {
        String sprayer = randomIp();
        for (int i = 0; i < 20; i++) {
            login(TestData.uniqueEmail("victim"), "Password1", sprayer).andExpect(status().isUnauthorized());
        }
        login(TestData.uniqueEmail("victim"), "Password1", sprayer).andExpect(status().isTooManyRequests());
    }
}
