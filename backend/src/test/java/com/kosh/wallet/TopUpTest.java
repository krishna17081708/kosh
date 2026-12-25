package com.kosh.wallet;

import com.kosh.TestcontainersConfig;
import org.springframework.context.annotation.Import;
import com.jayway.jsonpath.JsonPath;
import com.kosh.TestData;
import com.kosh.account.AccountRepository;
import com.kosh.auth.AuthService;
import com.kosh.common.BusinessDay;
import com.kosh.auth.JwtService;
import com.kosh.auth.RegisterRequest;
import com.kosh.ledger.LedgerEntry;
import com.kosh.ledger.LedgerEntryRepository;
import com.kosh.ledger.LedgerTransactionRepository;
import com.kosh.user.Role;
import com.kosh.user.User;
import com.kosh.user.UserRepository;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.ZoneId;
import java.util.List;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@Import(TestcontainersConfig.class) // throwaway MySQL in Docker
@SpringBootTest
@AutoConfigureMockMvc
@Transactional
class TopUpTest {

    @Autowired private MockMvc mockMvc;
    @Autowired private AuthService authService;
    @Autowired private JwtService jwtService;
    @Autowired private UserRepository users;
    @Autowired private AccountRepository accounts;
    @Autowired private LedgerTransactionRepository transactions;
    @Autowired private LedgerEntryRepository entries;

    private User user;

    private String token() {
        if (user == null) {
            user = authService.register(new RegisterRequest("Asha Rao", TestData.uniqueEmail("asha"), "correct-horse-42"));
        }
        return jwtService.issue(user);
    }

    private ResultActions topUp(String token, String amountJson) throws Exception {
        return topUp(token, UUID.randomUUID().toString(), amountJson); // a new send = a new key
    }

    private ResultActions topUp(String token, String key, String amountJson) throws Exception {
        var request = post("/api/wallet/topup").header("Authorization", "Bearer " + token)
                .contentType(MediaType.APPLICATION_JSON).content("{\"amount\":" + amountJson + "}");
        return mockMvc.perform(key == null ? request : request.header("Idempotency-Key", key));
    }

    private BigDecimal walletBalance() {
        return accounts.findByUserId(user.getId()).orElseThrow().getBalance();
    }

    @Test
    void topUpWritesTwoBalancedEntriesAndCreditsTheWallet() throws Exception {
        String json = topUp(token(), "1000.00")
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.status").value("COMPLETED"))
                .andExpect(jsonPath("$.balance").value(1000.00))
                .andReturn().getResponse().getContentAsString();

        String reference = JsonPath.read(json, "$.reference");
        Long txId = transactions.findByReference(reference).orElseThrow().getId();
        List<LedgerEntry> written = entries.findByTransactionId(txId);

        assertEquals(2, written.size());
        assertEquals(0, written.stream().map(LedgerEntry::getAmount).reduce(BigDecimal.ZERO, BigDecimal::add).signum(),
                "entries must sum to zero");
        assertEquals(0, walletBalance().compareTo(new BigDecimal("1000.00")));
    }

    @Test
    void perTopUpAndDailyLimitsAreEnforced() throws Exception {
        String token = token();
        topUp(token, "50000.01").andExpect(status().isUnprocessableContent())
                .andExpect(jsonPath("$.code").value("TOPUP_LIMIT_EXCEEDED"));

        topUp(token, "50000.00").andExpect(status().isCreated());
        topUp(token, "50000.00").andExpect(status().isCreated());   // exactly ₹1,00,000 today: allowed
        topUp(token, "1.00").andExpect(status().isUnprocessableContent())
                .andExpect(jsonPath("$.code").value("TOPUP_LIMIT_EXCEEDED"));

        assertEquals(0, walletBalance().compareTo(new BigDecimal("100000.00")), "rejected top-ups must not move money");
    }

    @Test
    void invalidAmountsAreRejectedNeverRounded() throws Exception {
        String token = token();
        for (String bad : List.of("0.50", "10.005", "-5.00", "null")) {
            topUp(token, bad).andExpect(status().isBadRequest())
                    .andExpect(jsonPath("$.code").value("VALIDATION_FAILED"));
        }
        assertEquals(0, walletBalance().signum());
    }

    @Test
    void sameKeyReplaysTheOriginalTopUpAndAddsMoneyOnce() throws Exception {
        String token = token();
        String key = UUID.randomUUID().toString();
        String first = topUp(token, key, "500.00").andExpect(status().isCreated()).andReturn().getResponse().getContentAsString();
        topUp(token, "200.00").andExpect(status().isCreated()); // another top-up in between: balance is now 700

        // The network dropped the first response; the client retries with the same key and body.
        String retry = topUp(token, key, "500").andExpect(status().isCreated()).andReturn().getResponse().getContentAsString();

        assertEquals(first, retry, "a replay returns the original response, including the balance at that time");
        assertEquals(0, walletBalance().compareTo(new BigDecimal("700.00")), "the retry must not add money again");
    }

    @Test
    void sameKeyDifferentAmountIs422AndMissingKeyIs400() throws Exception {
        String token = token();
        String key = UUID.randomUUID().toString();
        topUp(token, key, "500.00").andExpect(status().isCreated());

        topUp(token, key, "600.00").andExpect(status().isUnprocessableContent())
                .andExpect(jsonPath("$.code").value("IDEMPOTENCY_KEY_REUSED"));
        topUp(token, null, "100.00").andExpect(status().isBadRequest());
        topUp(token, "short", "100.00").andExpect(status().isBadRequest());

        assertEquals(0, walletBalance().compareTo(new BigDecimal("500.00")));
    }

    @Test
    void adminHasNoWalletAndGets403() throws Exception {
        User admin = users.save(new User("Kosh Admin", TestData.uniqueEmail("admin"), "unused", Role.ADMIN, Instant.now()));
        topUp(jwtService.issue(admin), "100.00").andExpect(status().isForbidden());
    }

    @Test
    void dayWindowFollowsKolkataMidnightNotUtc() {
        ZoneId kolkata = ZoneId.of("Asia/Kolkata");
        // 18:29:59 UTC = 23:59:59 IST on the 23rd; one second later it's the 24th in India, still the 23rd in UTC.
        Instant[] before = BusinessDay.window(Instant.parse("2026-12-23T18:29:59Z"), kolkata);
        Instant[] after = BusinessDay.window(Instant.parse("2026-12-23T18:30:00Z"), kolkata);

        assertEquals(Instant.parse("2026-12-22T18:30:00Z"), before[0]);
        assertNotEquals(before[0], after[0], "a new business day starts at Kolkata midnight");
        assertEquals(Instant.parse("2026-12-23T18:30:00Z"), after[0]);
    }
}
