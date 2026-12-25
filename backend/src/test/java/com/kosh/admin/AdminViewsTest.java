package com.kosh.admin;

import com.jayway.jsonpath.JsonPath;
import com.kosh.TestData;
import com.kosh.TestcontainersConfig;
import com.kosh.auth.AuthService;
import com.kosh.auth.JwtService;
import com.kosh.auth.RegisterRequest;
import com.kosh.user.Role;
import com.kosh.user.User;
import com.kosh.user.UserRepository;
import org.junit.jupiter.api.BeforeEach;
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
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * Admin views (PLAN §9): all transactions, the fraud review queue, fraud stats.
 * Story (test clock at noon, so no ODD_HOURS): Asha (new account) tops up ₹50,000, then
 *   ₹12,000 to Ravi  → NEW_ACCOUNT 20 + NEW_RECIPIENT_LARGE 25 = 45 → REVIEW (held)
 *   ₹300 to Ravi     → score 0 (NEW_ACCOUNT needs > ₹5,000, NEW_RECIPIENT_LARGE > ₹10,000) → ALLOW
 *   ₹30,000 to Kiran → NEW_ACCOUNT 20 + NEW_RECIPIENT_LARGE 25 + LARGE_AMOUNT 35 (> ₹20,000, < 3 completed) = 80 → BLOCK
 *     (BALANCE_DRAIN does not fire: 30,000 is under 90% of 37,700.)
 * The test database is shared with other test classes, so stats are asserted as DELTAS, not absolute numbers.
 */
@Import(TestcontainersConfig.class)
@SpringBootTest
@AutoConfigureMockMvc
@Transactional
class AdminViewsTest {

    @Autowired private MockMvc mockMvc;
    @Autowired private AuthService authService;
    @Autowired private JwtService jwtService;
    @Autowired private UserRepository users;

    private User admin;

    @BeforeEach
    void createAdmin() {
        admin = users.save(new User("Kosh Admin", TestData.uniqueEmail("admin"), "unused", Role.ADMIN, Instant.now()));
    }

    private User newUser(String name) {
        return authService.register(new RegisterRequest(name, TestData.uniqueEmail(name.toLowerCase()), "correct-horse-42"));
    }

    private ResultActions postAs(User who, String url, String json) throws Exception {
        return mockMvc.perform(post(url).header("Authorization", "Bearer " + jwtService.issue(who))
                .header("Idempotency-Key", UUID.randomUUID().toString())
                .contentType(MediaType.APPLICATION_JSON).content(json));
    }

    private String getAs(User who, String url) throws Exception {
        return mockMvc.perform(get(url).header("Authorization", "Bearer " + jwtService.issue(who)))
                .andExpect(status().isOk()).andReturn().getResponse().getContentAsString();
    }

    private String transfer(User from, User to, String amount, int expectedStatus) throws Exception {
        String body = postAs(from, "/api/transfers",
                        "{\"recipientEmail\":\"" + to.getEmail() + "\",\"amount\":" + amount + "}")
                .andExpect(status().is(expectedStatus)).andReturn().getResponse().getContentAsString();
        return JsonPath.read(body, "$.reference");
    }

    /** A JSON number may come back as Integer or Long; compare as long. */
    private static long num(String json, String path) {
        Object v = JsonPath.read(json, path);
        return v == null ? 0 : ((Number) v).longValue();
    }

    /** topRules is a list of {rule, hits}; a rule that never fired is absent, which counts as 0. */
    private static long hits(String statsJson, String rule) {
        List<Map<String, Object>> rows = JsonPath.read(statsJson, "$.topRules[?(@.rule == '" + rule + "')]");
        return rows.isEmpty() ? 0 : ((Number) rows.get(0).get("hits")).longValue();
    }

    @Test
    void statsQueueAndTransactionsReflectTheStory() throws Exception {
        String before = getAs(admin, "/api/admin/fraud/stats");

        User asha = newUser("Asha");
        User ravi = newUser("Ravi");
        User kiran = newUser("Kiran");
        postAs(asha, "/api/wallet/topup", "{\"amount\":50000.00}").andExpect(status().isCreated());
        String heldRef = transfer(asha, ravi, "12000.00", 202);
        String lunchRef = transfer(asha, ravi, "300.00", 201);
        String blockedRef = transfer(asha, kiran, "30000.00", 422);

        String after = getAs(admin, "/api/admin/fraud/stats");
        assertEquals(1, num(after, "$.decisions.ALLOW") - num(before, "$.decisions.ALLOW"));
        assertEquals(1, num(after, "$.decisions.REVIEW") - num(before, "$.decisions.REVIEW"));
        assertEquals(1, num(after, "$.decisions.BLOCK") - num(before, "$.decisions.BLOCK"));
        assertEquals(2, hits(after, "NEW_ACCOUNT") - hits(before, "NEW_ACCOUNT"));
        assertEquals(2, hits(after, "NEW_RECIPIENT_LARGE") - hits(before, "NEW_RECIPIENT_LARGE"));
        assertEquals(1, hits(after, "LARGE_AMOUNT") - hits(before, "LARGE_AMOUNT"));
        assertEquals(0, hits(after, "BALANCE_DRAIN") - hits(before, "BALANCE_DRAIN"));

        // Queue: the hold is there with its score, rules and expiry = createdAt + 48 h. Size 100 so other test
        // classes' committed holds don't push ours off the first page.
        String queue = getAs(admin, "/api/admin/fraud/queue?size=100");
        List<Map<String, Object>> ours = JsonPath.read(queue, "$.items[?(@.reference == '" + heldRef + "')]");
        assertEquals(1, ours.size());
        Map<String, Object> item = ours.get(0);
        assertEquals(45, ((Number) item.get("score")).intValue());
        assertEquals(asha.getEmail(), item.get("from"));
        assertEquals(ravi.getEmail(), item.get("to"));
        assertEquals(Duration.ofHours(48), Duration.between(Instant.parse((String) item.get("createdAt")),
                Instant.parse((String) item.get("expiresAt"))));
        List<String> rules = JsonPath.read(queue, "$.items[?(@.reference == '" + heldRef + "')].triggeredRules[*].rule");
        assertEquals(List.of("NEW_ACCOUNT", "NEW_RECIPIENT_LARGE"), rules.stream().sorted().toList());
        // Only holds are in the queue.
        assertEquals(0, ((List<?>) JsonPath.read(queue, "$.items[?(@.reference == '" + lunchRef + "')]")).size());

        // All transactions: admins see the blocked attempt and the hold, which users' histories filter (D14).
        String blocked = getAs(admin, "/api/admin/transactions?status=BLOCKED&size=100");
        List<Map<String, Object>> b = JsonPath.read(blocked, "$.items[?(@.reference == '" + blockedRef + "')]");
        assertEquals(1, b.size());
        assertEquals(kiran.getEmail(), b.get(0).get("to"));
        List<String> statuses = JsonPath.read(blocked, "$.items[*].status");
        assertEquals(List.of("BLOCKED"), statuses.stream().distinct().toList());

        // The top-up reads FUNDING → Asha: system accounts are labelled by type.
        String all = getAs(admin, "/api/admin/transactions?size=5");   // newest first: our 4 rows are at the top
        assertEquals(blockedRef, JsonPath.read(all, "$.items[0].reference"));
        assertEquals("SYSTEM_FUNDING", JsonPath.read(all, "$.items[3].from"));
        assertEquals(asha.getEmail(), JsonPath.read(all, "$.items[3].to"));
    }

    @Test
    void usersCannotSeeAdminViewsAndBadStatusIs400() throws Exception {
        User asha = newUser("Asha");
        for (String url : List.of("/api/admin/transactions", "/api/admin/fraud/queue", "/api/admin/fraud/stats")) {
            mockMvc.perform(get(url).header("Authorization", "Bearer " + jwtService.issue(asha)))
                    .andExpect(status().isForbidden());
        }
        mockMvc.perform(get("/api/admin/transactions?status=NOPE")
                        .header("Authorization", "Bearer " + jwtService.issue(admin)))
                .andExpect(status().isBadRequest());
    }
}
