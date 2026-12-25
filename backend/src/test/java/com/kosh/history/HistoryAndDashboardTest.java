package com.kosh.history;

import com.jayway.jsonpath.JsonPath;
import com.kosh.TestData;
import com.kosh.TestcontainersConfig;
import com.kosh.auth.AuthService;
import com.kosh.auth.JwtService;
import com.kosh.auth.RegisterRequest;
import com.kosh.user.Role;
import com.kosh.user.User;
import com.kosh.user.UserRepository;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.annotation.Import;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.transaction.annotation.Transactional;

import java.time.Instant;
import java.util.UUID;

import static org.hamcrest.Matchers.hasSize;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * GET /api/transactions, /api/transactions/{ref} and /api/dashboard/summary (PLAN §9, D14, D20).
 * Story: Asha tops up ₹50,000, sends Ravi ₹12,000 (held: NEW_ACCOUNT + NEW_RECIPIENT_LARGE = 45), then ₹300 "lunch".
 */
@Import(TestcontainersConfig.class)
@SpringBootTest
@AutoConfigureMockMvc
@Transactional
class HistoryAndDashboardTest {

    @Autowired private MockMvc mockMvc;
    @Autowired private AuthService authService;
    @Autowired private JwtService jwtService;
    @Autowired private UserRepository users;

    private User asha;
    private User ravi;
    private String heldRef;
    private String lunchRef;

    private User newUser(String name) {
        return authService.register(new RegisterRequest(name, TestData.uniqueEmail(name.toLowerCase()), "correct-horse-42"));
    }

    private ResultActions postAs(User who, String url, String json) throws Exception {
        return mockMvc.perform(post(url).header("Authorization", "Bearer " + jwtService.issue(who))
                .header("Idempotency-Key", UUID.randomUUID().toString())
                .contentType(MediaType.APPLICATION_JSON).content(json));
    }

    private ResultActions getAs(User who, String url) throws Exception {
        return mockMvc.perform(get(url).header("Authorization", "Bearer " + jwtService.issue(who)));
    }

    private void story() throws Exception {
        asha = newUser("Asha");
        ravi = newUser("Ravi");
        postAs(asha, "/api/wallet/topup", "{\"amount\":50000.00}").andExpect(status().isCreated());
        heldRef = JsonPath.read(postAs(asha, "/api/transfers",
                        "{\"recipientEmail\":\"" + ravi.getEmail() + "\",\"amount\":12000.00,\"note\":\"rent\"}")
                .andExpect(status().isAccepted()).andReturn().getResponse().getContentAsString(), "$.reference");
        lunchRef = JsonPath.read(postAs(asha, "/api/transfers",
                        "{\"recipientEmail\":\"" + ravi.getEmail() + "\",\"amount\":300.00,\"note\":\"lunch\"}")
                .andExpect(status().isCreated()).andReturn().getResponse().getContentAsString(), "$.reference");
    }

    @Test
    void senderSeesEverythingReceiverSeesOnlyCompletedAndStrangersSeeNothing() throws Exception {
        story();

        getAs(asha, "/api/transactions").andExpect(status().isOk())
                .andExpect(jsonPath("$.items", hasSize(3)))                       // newest first
                .andExpect(jsonPath("$.items[0].reference").value(lunchRef))
                .andExpect(jsonPath("$.items[0].direction").value("OUT"))
                .andExpect(jsonPath("$.items[0].category").value("FOOD"))
                .andExpect(jsonPath("$.items[0].counterpartyEmail").value(ravi.getEmail()))
                .andExpect(jsonPath("$.items[1].status").value("PENDING_REVIEW"))  // the sender sees the hold
                .andExpect(jsonPath("$.items[2].type").value("TOPUP"))
                .andExpect(jsonPath("$.items[2].direction").value("IN"))
                .andExpect(jsonPath("$.items[2].counterpartyEmail").doesNotExist());

        // D14: the receiver sees the lunch, not the hold, and can't fetch the hold by reference either.
        getAs(ravi, "/api/transactions").andExpect(jsonPath("$.items", hasSize(1)))
                .andExpect(jsonPath("$.items[0].reference").value(lunchRef))
                .andExpect(jsonPath("$.items[0].direction").value("IN"));
        getAs(ravi, "/api/transactions/" + heldRef).andExpect(status().isNotFound());
        getAs(ravi, "/api/transactions/" + lunchRef).andExpect(status().isOk());

        // Someone else's transaction: 404, the same as one that doesn't exist (no confirmation that it exists).
        getAs(newUser("Kiran"), "/api/transactions/" + lunchRef).andExpect(status().isNotFound())
                .andExpect(jsonPath("$.code").value("TRANSACTION_NOT_FOUND"));

        // Filter and paging.
        getAs(asha, "/api/transactions?type=TOPUP").andExpect(jsonPath("$.items", hasSize(1)));
        getAs(asha, "/api/transactions?page=0&size=1").andExpect(jsonPath("$.items", hasSize(1)))
                .andExpect(jsonPath("$.totalItems").value(3)).andExpect(jsonPath("$.totalPages").value(3));
    }

    @Test
    void approvedHoldAppearsForTheReceiverOnceWithoutSettlementRows() throws Exception {
        story();
        User admin = users.save(new User("Kosh Admin", TestData.uniqueEmail("admin"), "unused", Role.ADMIN, Instant.now()));
        mockMvc.perform(post("/api/admin/fraud/" + heldRef + "/approve")
                .header("Authorization", "Bearer " + jwtService.issue(admin))).andExpect(status().isOk());

        // The transfer itself, now COMPLETED; the internal HOLD_RELEASE row is never listed.
        getAs(ravi, "/api/transactions").andExpect(jsonPath("$.items", hasSize(2)))
                .andExpect(jsonPath("$.items[?(@.type == 'HOLD_RELEASE')]", hasSize(0)))
                .andExpect(jsonPath("$.items[?(@.reference == '" + heldRef + "')].status").value("COMPLETED"));
        getAs(admin, "/api/transactions").andExpect(status().isForbidden()); // admins have no wallet (D15)
    }

    @Test
    void dashboardCountsOnlyMoneyThatMoved() throws Exception {
        story();

        getAs(asha, "/api/dashboard/summary?days=7").andExpect(status().isOk())
                .andExpect(jsonPath("$.balance").value(37700.00))
                .andExpect(jsonPath("$.onHold").value(12000.00))
                .andExpect(jsonPath("$.daily", hasSize(7)))                      // every day, even empty ones
                .andExpect(jsonPath("$.daily[6].moneyIn").value(50000.00))       // today = last
                .andExpect(jsonPath("$.daily[6].moneyOut").value(300.00))        // the hold is not "spent"
                .andExpect(jsonPath("$.spendingByCategory", hasSize(1)))
                .andExpect(jsonPath("$.spendingByCategory[0].category").value("FOOD"));
        getAs(asha, "/api/dashboard/summary?days=0").andExpect(status().isBadRequest());
        getAs(asha, "/api/dashboard/summary?days=91").andExpect(status().isBadRequest());
    }
}
