package com.kosh.transfer;

import com.jayway.jsonpath.JsonPath;
import com.kosh.TestData;
import com.kosh.TestcontainersConfig;
import com.kosh.category.Category;
import com.kosh.account.AccountLocker;
import com.kosh.account.AccountRepository;
import com.kosh.account.SystemAccounts;
import com.kosh.auth.AuthService;
import com.kosh.auth.JwtService;
import com.kosh.auth.RegisterRequest;
import com.kosh.ledger.LedgerEntry;
import com.kosh.ledger.LedgerEntryRepository;
import com.kosh.ledger.LedgerService;
import com.kosh.ledger.LedgerTransaction;
import com.kosh.ledger.LedgerTransactionRepository;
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
import java.time.Instant;
import java.util.List;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * Business rules only (limits, balance, recipients, idempotency). Fraud is switched off here by moving the
 * thresholds out of reach: a ₹50,000 transfer from a brand-new account would otherwise be BLOCKED, and these tests
 * would be testing two things at once. Fraud decisions are tested in FraudFlowTest.
 * Cost: different properties = a second Spring context (one more startup in the test run).
 */
@Import(TestcontainersConfig.class)
@SpringBootTest(properties = {"kosh.fraud.review-at=1000", "kosh.fraud.block-at=2000"})
@AutoConfigureMockMvc
@Transactional
class TransferTest {

    @Autowired private MockMvc mockMvc;
    @Autowired private AuthService authService;
    @Autowired private JwtService jwtService;
    @Autowired private UserRepository users;
    @Autowired private AccountRepository accounts;
    @Autowired private AccountLocker locker;
    @Autowired private SystemAccounts system;
    @Autowired private LedgerService ledger;
    @Autowired private LedgerTransactionRepository transactions;
    @Autowired private LedgerEntryRepository entries;

    private User newUser(String name) {
        return authService.register(new RegisterRequest(name, TestData.uniqueEmail(name.toLowerCase()), "correct-horse-42"));
    }

    /** Funds a wallet straight through the ledger (bypasses top-up limits, still double-entry). */
    private void fund(User user, String amount) {
        Long walletId = accounts.findWalletIdByUserId(user.getId()).orElseThrow();
        Long fundingId = system.fundingAccountId();
        BigDecimal value = new BigDecimal(amount);
        ledger.post(new LedgerTransaction("KSH-" + UUID.randomUUID(), null, TransactionType.TOPUP,
                        TransactionStatus.COMPLETED, value, fundingId, walletId, Instant.now()),
                List.of(Leg.debit(fundingId, value), Leg.credit(walletId, value)),
                locker.lock(List.of(walletId, fundingId)));
    }

    /** A new send: a fresh Idempotency-Key, like a real client. */
    private ResultActions send(User from, String toEmail, String amount) throws Exception {
        return send(from, UUID.randomUUID().toString(), toEmail, amount, "lunch");
    }

    private ResultActions send(User from, String key, String toEmail, String amount, String note) throws Exception {
        return mockMvc.perform(post("/api/transfers").header("Authorization", "Bearer " + jwtService.issue(from))
                .header("Idempotency-Key", key)
                .contentType(MediaType.APPLICATION_JSON)
                .content("""
                        {"recipientEmail":"%s","amount":%s,"note":"%s"}""".formatted(toEmail, amount, note)));
    }

    private BigDecimal balance(User user) {
        return accounts.findByUserId(user.getId()).orElseThrow().getBalance();
    }

    @Test
    void transferMovesMoneyWithTwoBalancedEntries() throws Exception {
        User asha = newUser("Asha");
        User ravi = newUser("Ravi");
        fund(asha, "1000.00");

        String json = send(asha, ravi.getEmail(), "300.00")
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.status").value("COMPLETED"))
                .andExpect(jsonPath("$.note").value("lunch"))
                .andReturn().getResponse().getContentAsString();

        assertEquals(0, balance(asha).compareTo(new BigDecimal("700.00")));
        assertEquals(0, balance(ravi).compareTo(new BigDecimal("300.00")));
        LedgerTransaction stored = transactions.findByReference(JsonPath.read(json, "$.reference")).orElseThrow();
        assertEquals(Category.FOOD, stored.getCategory(), "note 'lunch' is categorised by the facade");
        Long txId = stored.getId();
        List<LedgerEntry> written = entries.findByTransactionId(txId);
        assertEquals(2, written.size());
        assertEquals(0, written.stream().map(LedgerEntry::getAmount).reduce(BigDecimal.ZERO, BigDecimal::add).signum());
    }

    @Test
    void insufficientBalanceIs422AndStoresNothing() throws Exception {
        User asha = newUser("Asha");
        User ravi = newUser("Ravi");
        fund(asha, "100.00");
        long before = transactions.count();

        send(asha, ravi.getEmail(), "100.01")
                .andExpect(status().isUnprocessableContent())
                .andExpect(jsonPath("$.code").value("INSUFFICIENT_BALANCE"));

        assertEquals(before, transactions.count(), "business-rule failures are not stored (D8)");
        assertEquals(0, balance(asha).compareTo(new BigDecimal("100.00")));
        assertEquals(0, balance(ravi).signum());
    }

    @Test
    void recipientRules() throws Exception {
        User asha = newUser("Asha");
        fund(asha, "100.00");
        User admin = users.save(new User("Kosh Admin", TestData.uniqueEmail("admin"), "unused", Role.ADMIN, Instant.now()));

        send(asha, asha.getEmail(), "10.00").andExpect(status().isUnprocessableContent())
                .andExpect(jsonPath("$.code").value("SELF_TRANSFER"));
        send(asha, TestData.uniqueEmail("nobody"), "10.00").andExpect(status().isNotFound())
                .andExpect(jsonPath("$.code").value("USER_NOT_FOUND"));
        // Admin has no wallet: generic answer, same as a frozen wallet (D15, D20).
        send(asha, admin.getEmail(), "10.00").andExpect(status().isUnprocessableContent())
                .andExpect(jsonPath("$.code").value("RECIPIENT_UNAVAILABLE"));
        assertEquals(0, balance(asha).compareTo(new BigDecimal("100.00")));
    }

    @Test
    void perTransferAndDailyLimits() throws Exception {
        User asha = newUser("Asha");
        User ravi = newUser("Ravi");
        fund(asha, "200000.00"); // more than the daily limit, so the limit (not the balance) is what stops her

        send(asha, ravi.getEmail(), "50000.01").andExpect(status().isUnprocessableContent())
                .andExpect(jsonPath("$.code").value("TRANSFER_LIMIT_EXCEEDED"));
        send(asha, ravi.getEmail(), "50000.00").andExpect(status().isCreated());
        send(asha, ravi.getEmail(), "50000.00").andExpect(status().isCreated()); // exactly ₹1,00,000 today
        send(asha, ravi.getEmail(), "1.00").andExpect(status().isUnprocessableContent())
                .andExpect(jsonPath("$.code").value("DAILY_LIMIT_EXCEEDED"));

        assertEquals(0, balance(ravi).compareTo(new BigDecimal("100000.00")));
    }

    @Test
    void sameKeySameRequestReplaysTheOriginalAndMovesMoneyOnce() throws Exception {
        User asha = newUser("Asha");
        User ravi = newUser("Ravi");
        fund(asha, "1000.00");
        String key = UUID.randomUUID().toString();

        String first = send(asha, key, ravi.getEmail(), "300.00", "lunch")
                .andExpect(status().isCreated()).andReturn().getResponse().getContentAsString();
        // The retry writes "300" instead of "300.00": same amount, so same fingerprint, so a replay.
        String retry = send(asha, key, ravi.getEmail(), "300", "lunch")
                .andExpect(status().isCreated()).andReturn().getResponse().getContentAsString();

        assertEquals((String) JsonPath.read(first, "$.reference"), JsonPath.read(retry, "$.reference"));
        assertEquals(0, balance(asha).compareTo(new BigDecimal("700.00")), "money must move only once");
        assertEquals(0, balance(ravi).compareTo(new BigDecimal("300.00")));
    }

    @Test
    void sameKeyDifferentRequestIs422AndMovesNothing() throws Exception {
        User asha = newUser("Asha");
        User ravi = newUser("Ravi");
        fund(asha, "1000.00");
        String key = UUID.randomUUID().toString();

        send(asha, key, ravi.getEmail(), "300.00", "lunch").andExpect(status().isCreated());
        send(asha, key, ravi.getEmail(), "400.00", "lunch")
                .andExpect(status().isUnprocessableContent())
                .andExpect(jsonPath("$.code").value("IDEMPOTENCY_KEY_REUSED"));

        assertEquals(0, balance(asha).compareTo(new BigDecimal("700.00")));
    }

    @Test
    void missingOrMalformedIdempotencyKeyIs400() throws Exception {
        User asha = newUser("Asha");
        User ravi = newUser("Ravi");
        fund(asha, "1000.00");

        mockMvc.perform(post("/api/transfers").header("Authorization", "Bearer " + jwtService.issue(asha))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"recipientEmail\":\"" + ravi.getEmail() + "\",\"amount\":10.00}"))
                .andExpect(status().isBadRequest());
        send(asha, "bad key!", ravi.getEmail(), "10.00", "x").andExpect(status().isBadRequest());

        assertEquals(0, balance(asha).compareTo(new BigDecimal("1000.00")));
    }
}
