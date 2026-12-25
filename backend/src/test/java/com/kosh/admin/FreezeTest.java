package com.kosh.admin;

import com.jayway.jsonpath.JsonPath;
import com.kosh.TestData;
import com.kosh.TestcontainersConfig;
import com.kosh.account.AccountLocker;
import com.kosh.account.AccountRepository;
import com.kosh.account.SystemAccounts;
import com.kosh.auth.AuthService;
import com.kosh.auth.JwtService;
import com.kosh.auth.RegisterRequest;
import com.kosh.ledger.LedgerService;
import com.kosh.ledger.LedgerTransaction;
import com.kosh.ledger.Leg;
import com.kosh.ledger.TransactionStatus;
import com.kosh.ledger.TransactionType;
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

import java.math.BigDecimal;
import java.time.Clock;
import java.time.Instant;
import java.util.List;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/** Freeze / unfreeze (PLAN §9) and what a frozen wallet may and may not do (D13, D20). Real fraud settings. */
@Import(TestcontainersConfig.class)
@SpringBootTest
@AutoConfigureMockMvc
@Transactional
class FreezeTest {

    @Autowired private MockMvc mockMvc;
    @Autowired private AuthService authService;
    @Autowired private JwtService jwtService;
    @Autowired private UserRepository users;
    @Autowired private AccountRepository accounts;
    @Autowired private AccountLocker locker;
    @Autowired private SystemAccounts system;
    @Autowired private LedgerService ledger;
    @Autowired private Clock clock;

    private User newUser(String name) {
        return authService.register(new RegisterRequest(name, TestData.uniqueEmail(name.toLowerCase()), "correct-horse-42"));
    }

    private User newAdmin() {
        return users.save(new User("Kosh Admin", TestData.uniqueEmail("admin"), "unused", Role.ADMIN, Instant.now()));
    }

    private Long wallet(User u) {
        return accounts.findWalletIdByUserId(u.getId()).orElseThrow();
    }

    private BigDecimal balance(User u) {
        return accounts.findById(wallet(u)).orElseThrow().getBalance();
    }

    private void fund(User user, String amount) {
        Long walletId = wallet(user);
        Long fundingId = system.fundingAccountId();
        BigDecimal value = new BigDecimal(amount);
        ledger.post(new LedgerTransaction("KSH-" + UUID.randomUUID(), null, TransactionType.TOPUP,
                        TransactionStatus.COMPLETED, value, fundingId, walletId, clock.instant()),
                List.of(Leg.debit(fundingId, value), Leg.credit(walletId, value)), locker.lock(List.of(walletId, fundingId)));
    }

    private ResultActions send(User from, User to, String amount) throws Exception {
        return mockMvc.perform(post("/api/transfers").header("Authorization", "Bearer " + jwtService.issue(from))
                .header("Idempotency-Key", UUID.randomUUID().toString()).contentType(MediaType.APPLICATION_JSON)
                .content("{\"recipientEmail\":\"" + to.getEmail() + "\",\"amount\":" + amount + "}"));
    }

    private ResultActions topUp(User who, String amount) throws Exception {
        return mockMvc.perform(post("/api/wallet/topup").header("Authorization", "Bearer " + jwtService.issue(who))
                .header("Idempotency-Key", UUID.randomUUID().toString()).contentType(MediaType.APPLICATION_JSON)
                .content("{\"amount\":" + amount + "}"));
    }

    private ResultActions admin(User admin, String path) throws Exception {
        return mockMvc.perform(post("/api/admin" + path).header("Authorization", "Bearer " + jwtService.issue(admin)));
    }

    @Test
    void frozenWalletCanNeitherSendNorTopUpNorReceiveUntilUnfrozen() throws Exception {
        User admin = newAdmin();
        User asha = newUser("Asha");
        User ravi = newUser("Ravi");
        fund(asha, "1000.00");
        fund(ravi, "500.00");

        admin(admin, "/accounts/" + wallet(asha) + "/freeze").andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("FROZEN"));
        admin(admin, "/accounts/" + wallet(asha) + "/freeze").andExpect(status().isOk()); // idempotent

        send(asha, ravi, "100.00").andExpect(status().isUnprocessableContent())
                .andExpect(jsonPath("$.code").value("ACCOUNT_FROZEN"));
        topUp(asha, "100.00").andExpect(status().isUnprocessableContent())
                .andExpect(jsonPath("$.code").value("ACCOUNT_FROZEN"));
        // The sender of money TO a frozen wallet gets the generic answer: don't reveal another user's status (D20).
        send(ravi, asha, "100.00").andExpect(status().isUnprocessableContent())
                .andExpect(jsonPath("$.code").value("RECIPIENT_UNAVAILABLE"));
        assertEquals(0, balance(asha).compareTo(new BigDecimal("1000.00")));
        assertEquals(0, balance(ravi).compareTo(new BigDecimal("500.00")));

        admin(admin, "/accounts/" + wallet(asha) + "/unfreeze").andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("ACTIVE"));
        send(asha, ravi, "100.00").andExpect(status().isCreated());
    }

    @Test
    void approveIsRefusedForAFrozenReceiverButRejectRefundsAFrozenSender() throws Exception {
        User admin = newAdmin();
        User asha = newUser("Asha");
        User ravi = newUser("Ravi");
        fund(asha, "50000.00");
        // NEW_ACCOUNT 20 + NEW_RECIPIENT_LARGE 25 = 45 → held.
        String reference = JsonPath.read(send(asha, ravi, "12000.00").andExpect(status().isAccepted())
                .andReturn().getResponse().getContentAsString(), "$.reference");

        admin(admin, "/accounts/" + wallet(ravi) + "/freeze").andExpect(status().isOk());
        admin(admin, "/fraud/" + reference + "/approve").andExpect(status().isUnprocessableContent())
                .andExpect(jsonPath("$.code").value("RECEIVER_NOT_ACTIVE"));
        assertEquals(0, balance(ravi).signum(), "freezing stops money flowing IN (D13)");

        // Freezing the sender too must not trap the money: a refund goes back to its owner (D13).
        admin(admin, "/accounts/" + wallet(asha) + "/freeze").andExpect(status().isOk());
        admin(admin, "/fraud/" + reference + "/reject").andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("REJECTED"));
        assertEquals(0, balance(asha).compareTo(new BigDecimal("50000.00")));
    }

    /** Security review finding #2: every real status change records which admin did it and when. */
    @Test
    void everyStatusChangeIsAuditedWithTheAdminWhoMadeIt() throws Exception {
        User first = newAdmin();
        User second = newAdmin();
        User asha = newUser("Asha");
        String history = "/api/admin/accounts/" + wallet(asha) + "/status-changes";

        admin(first, "/accounts/" + wallet(asha) + "/freeze").andExpect(status().isOk());
        admin(first, "/accounts/" + wallet(asha) + "/freeze").andExpect(status().isOk()); // no change → no row
        admin(second, "/accounts/" + wallet(asha) + "/unfreeze").andExpect(status().isOk());
        admin(first, "/accounts/" + system.fundingAccountId() + "/freeze")             // refused → no row
                .andExpect(status().isUnprocessableContent());

        String json = mockMvc.perform(get(history).header("Authorization", "Bearer " + jwtService.issue(first)))
                .andExpect(status().isOk()).andReturn().getResponse().getContentAsString();
        List<Object> rows = JsonPath.read(json, "$");
        assertEquals(2, rows.size());
        // Newest first: the unfreeze by the second admin, then the freeze by the first.
        assertEquals("FROZEN", JsonPath.read(json, "$[0].oldStatus"));
        assertEquals("ACTIVE", JsonPath.read(json, "$[0].newStatus"));
        assertEquals(second.getId(), ((Number) JsonPath.read(json, "$[0].changedBy")).longValue());
        assertEquals("ACTIVE", JsonPath.read(json, "$[1].oldStatus"));
        assertEquals("FROZEN", JsonPath.read(json, "$[1].newStatus"));
        assertEquals(first.getId(), ((Number) JsonPath.read(json, "$[1].changedBy")).longValue());

        // The trail is admin-only, like every /api/admin/** route.
        mockMvc.perform(get(history).header("Authorization", "Bearer " + jwtService.issue(asha)))
                .andExpect(status().isForbidden());
        mockMvc.perform(get("/api/admin/accounts/999999999/status-changes")
                .header("Authorization", "Bearer " + jwtService.issue(first))).andExpect(status().isNotFound());
    }

    @Test
    void onlyAdminsFreezeAndOnlyUserWallets() throws Exception {
        User asha = newUser("Asha");
        User admin = newAdmin();

        admin(asha, "/accounts/" + wallet(asha) + "/freeze").andExpect(status().isForbidden());
        admin(admin, "/accounts/" + system.fundingAccountId() + "/freeze").andExpect(status().isUnprocessableContent())
                .andExpect(jsonPath("$.code").value("NOT_A_USER_WALLET"));
        admin(admin, "/accounts/999999999/freeze").andExpect(status().isNotFound());

        // Newest first: the admin, then Asha. Admin has no wallet (D15); no password hash in the output.
        String json = mockMvc.perform(get("/api/admin/users?page=0&size=2")
                        .header("Authorization", "Bearer " + jwtService.issue(admin)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.items[0].email").value(admin.getEmail()))
                .andExpect(jsonPath("$.items[0].walletId").doesNotExist())
                .andExpect(jsonPath("$.items[1].email").value(asha.getEmail()))
                .andExpect(jsonPath("$.items[1].walletStatus").value("ACTIVE"))
                .andExpect(jsonPath("$.size").value(2))
                .andReturn().getResponse().getContentAsString();
        assertFalse(json.toLowerCase().contains("password"), json);
    }
}
