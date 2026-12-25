package com.kosh.ledger;

import com.kosh.TestData;
import com.kosh.TestcontainersConfig;
import com.kosh.account.AccountLocker;
import com.kosh.account.AccountRepository;
import com.kosh.account.SystemAccounts;
import com.kosh.auth.AuthService;
import com.kosh.auth.JwtService;
import com.kosh.auth.RegisterRequest;
import com.kosh.ledger.LedgerHealthService.InvariantResult;
import com.kosh.user.Role;
import com.kosh.user.User;
import com.kosh.user.UserRepository;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.annotation.Import;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.time.Clock;
import java.time.Instant;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Collectors;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * The 4 invariants (PLAN §4, D21). The shared test database must be healthy after everything the other tests
 * committed, and each check must catch the corruption it exists for. Corruption is done with raw SQL, the way a
 * bad manual fix would do it, inside this test's transaction, so it is rolled back afterwards.
 */
@Import(TestcontainersConfig.class)
@SpringBootTest
@AutoConfigureMockMvc
@Transactional
class LedgerHealthTest {

    @Autowired private MockMvc mockMvc;
    @Autowired private LedgerHealthService health;
    @Autowired private JdbcTemplate jdbc;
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

    private Long fundedWallet(User u, String amount) {
        Long walletId = accounts.findWalletIdByUserId(u.getId()).orElseThrow();
        Long fundingId = system.fundingAccountId();
        BigDecimal value = new BigDecimal(amount);
        ledger.post(new LedgerTransaction("KSH-" + UUID.randomUUID(), null, TransactionType.TOPUP,
                        TransactionStatus.COMPLETED, value, fundingId, walletId, clock.instant()),
                List.of(Leg.debit(fundingId, value), Leg.credit(walletId, value)), locker.lock(List.of(walletId, fundingId)));
        return walletId;
    }

    private Set<String> failing() {
        return health.check().invariants().stream().filter(r -> !r.ok()).map(InvariantResult::name)
                .collect(Collectors.toSet());
    }

    @Test
    void healthyAfterRealActivityAndAdminOnly() throws Exception {
        User asha = newUser("Asha");
        User ravi = newUser("Ravi");
        User admin = users.save(new User("Kosh Admin", TestData.uniqueEmail("admin"), "unused", Role.ADMIN, Instant.now()));
        fundedWallet(asha, "50000.00");
        for (String amount : List.of("12000.00", "300.00")) { // one hold (REVIEW) and one completed transfer
            mockMvc.perform(post("/api/transfers").header("Authorization", "Bearer " + jwtService.issue(asha))
                    .header("Idempotency-Key", UUID.randomUUID().toString()).contentType(MediaType.APPLICATION_JSON)
                    .content("{\"recipientEmail\":\"" + ravi.getEmail() + "\",\"amount\":" + amount + "}"));
        }

        mockMvc.perform(get("/api/admin/ledger/health").header("Authorization", "Bearer " + jwtService.issue(admin)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.healthy").value(true))
                .andExpect(jsonPath("$.invariants.length()").value(4));
        mockMvc.perform(get("/api/admin/ledger/health").header("Authorization", "Bearer " + jwtService.issue(asha)))
                .andExpect(status().isForbidden());
    }

    @Test
    void eachInvariantCatchesTheCorruptionItExistsFor() {
        Long wallet = fundedWallet(newUser("Asha"), "1000.00");
        assertEquals(Set.of(), failing(), "the database must start healthy");

        // 2. A balance edited by hand, without an entry.
        jdbc.update("UPDATE accounts SET balance = balance + 1 WHERE id = ?", wallet);
        assertEquals(Set.of("BALANCE_EQUALS_ENTRIES"), failing());
        jdbc.update("UPDATE accounts SET balance = balance - 1 WHERE id = ?", wallet);

        // 1. An entry with no opposite leg: money created from nothing (and the balance no longer matches either).
        Long anyTx = jdbc.queryForObject("SELECT transaction_id FROM ledger_entries WHERE account_id = ? LIMIT 1",
                Long.class, wallet);
        jdbc.update("INSERT INTO ledger_entries (transaction_id, account_id, amount, balance_after, created_at) "
                + "VALUES (?, ?, 5.00, 0, UTC_TIMESTAMP(6))", anyTx, wallet);
        assertEquals(Set.of("ENTRIES_SUM_TO_ZERO", "BALANCE_EQUALS_ENTRIES"), failing());
        jdbc.update("DELETE FROM ledger_entries WHERE transaction_id = ? AND amount = 5.00", anyTx);

        // 3. A transfer marked PENDING_REVIEW whose money never reached SYSTEM_HOLD.
        jdbc.update("INSERT INTO transactions (reference, type, status, amount, from_account_id, to_account_id, created_at) "
                + "VALUES (?, 'TRANSFER', 'PENDING_REVIEW', 7.00, ?, ?, UTC_TIMESTAMP(6))",
                "KSH-" + UUID.randomUUID(), wallet, wallet);
        assertEquals(Set.of("HOLD_EQUALS_PENDING"), failing());

        // 4. ...and stuck for 3 days: the expiry job should have refunded it long ago.
        jdbc.update("UPDATE transactions SET created_at = UTC_TIMESTAMP(6) - INTERVAL 3 DAY "
                + "WHERE status = 'PENDING_REVIEW' AND amount = 7.00 AND from_account_id = ?", wallet);
        assertEquals(Set.of("HOLD_EQUALS_PENDING", "NO_OVERDUE_HOLDS"), failing());
    }
}
