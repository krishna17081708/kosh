package com.kosh.fraud;

import com.jayway.jsonpath.JsonPath;
import com.kosh.TestData;
import com.kosh.TestcontainersConfig;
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
import java.time.Clock;
import java.time.Instant;
import java.util.List;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/** Approve / reject of a held transfer over HTTP (PLAN §6 hold resolution, §12 hold flow, D3). */
@Import(TestcontainersConfig.class)
@SpringBootTest
@AutoConfigureMockMvc
@Transactional
class HoldReviewTest {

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
    @Autowired private FraudAssessmentRepository assessments;
    @Autowired private Clock clock;

    private User asha;
    private User ravi;
    private User admin;

    private User newUser(String name) {
        return authService.register(new RegisterRequest(name, TestData.uniqueEmail(name.toLowerCase()), "correct-horse-42"));
    }

    private BigDecimal balance(Long accountId) {
        return accounts.findById(accountId).orElseThrow().getBalance();
    }

    private Long wallet(User u) {
        return accounts.findWalletIdByUserId(u.getId()).orElseThrow();
    }

    /** Asha (new, ₹50,000) sends Ravi ₹12,000: NEW_ACCOUNT 20 + NEW_RECIPIENT_LARGE 25 = 45 → held. */
    private String holdTwelveThousand() throws Exception {
        asha = newUser("Asha");
        ravi = newUser("Ravi");
        admin = users.save(new User("Kosh Admin", TestData.uniqueEmail("admin"), "unused", Role.ADMIN, Instant.now()));
        Long fundingId = system.fundingAccountId();
        BigDecimal fifty = new BigDecimal("50000.00");
        ledger.post(new LedgerTransaction("KSH-" + UUID.randomUUID(), null, TransactionType.TOPUP,
                        TransactionStatus.COMPLETED, fifty, fundingId, wallet(asha), clock.instant()),
                List.of(Leg.debit(fundingId, fifty), Leg.credit(wallet(asha), fifty)),
                locker.lock(List.of(wallet(asha), fundingId)));

        String json = mockMvc.perform(post("/api/transfers").header("Authorization", "Bearer " + jwtService.issue(asha))
                        .header("Idempotency-Key", UUID.randomUUID().toString()).contentType(MediaType.APPLICATION_JSON)
                        .content("{\"recipientEmail\":\"" + ravi.getEmail() + "\",\"amount\":12000.00}"))
                .andExpect(status().isAccepted()).andReturn().getResponse().getContentAsString();
        return JsonPath.read(json, "$.reference");
    }

    private ResultActions resolve(User who, String reference, String action) throws Exception {
        return mockMvc.perform(post("/api/admin/fraud/" + reference + "/" + action)
                .header("Authorization", "Bearer " + jwtService.issue(who)));
    }

    @Test
    void approveReleasesTheHoldToTheReceiverOnceAndRecordsTheReviewer() throws Exception {
        String reference = holdTwelveThousand();
        Long holdId = system.holdAccountId();
        BigDecimal holdBefore = balance(holdId);

        String json = resolve(admin, reference, "approve").andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("COMPLETED"))
                .andExpect(jsonPath("$.outcome").value("APPROVED"))
                .andReturn().getResponse().getContentAsString();

        assertEquals(0, balance(wallet(ravi)).compareTo(new BigDecimal("12000.00")));
        assertEquals(0, balance(wallet(asha)).compareTo(new BigDecimal("38000.00")));
        assertEquals(0, holdBefore.subtract(balance(holdId)).compareTo(new BigDecimal("12000.00")), "HOLD paid out");

        LedgerTransaction original = transactions.findByReference(reference).orElseThrow();
        assertNotNull(original.getResolvedAt());
        FraudAssessment a = assessments.findByTransactionId(original.getId()).orElseThrow();
        assertEquals(ReviewOutcome.APPROVED, a.getReviewOutcome());
        assertEquals(ReviewerType.ADMIN, a.getReviewedByType());
        assertEquals(admin.getId(), a.getReviewedBy(), "the reviewer comes from the token");

        LedgerTransaction release = transactions.findByReference(JsonPath.read(json, "$.settlementReference")).orElseThrow();
        assertEquals(TransactionType.HOLD_RELEASE, release.getType());
        assertEquals(original.getId(), release.getRelatedTransactionId());
        assertEquals(0, entries.findByTransactionId(release.getId()).stream().map(LedgerEntry::getAmount)
                .reduce(BigDecimal.ZERO, BigDecimal::add).signum(), "release entries must sum to zero");

        // Resolve once (D3): a retry or a second admin gets 409, and no money moves again.
        resolve(admin, reference, "approve").andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("ALREADY_RESOLVED"));
        resolve(admin, reference, "reject").andExpect(status().isConflict());
        assertEquals(0, balance(wallet(ravi)).compareTo(new BigDecimal("12000.00")));
    }

    @Test
    void rejectRefundsTheSender() throws Exception {
        String reference = holdTwelveThousand();

        resolve(admin, reference, "reject").andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("REJECTED"));

        assertEquals(0, balance(wallet(asha)).compareTo(new BigDecimal("50000.00")), "money back to its owner");
        assertEquals(0, balance(wallet(ravi)).signum());
        LedgerTransaction original = transactions.findByReference(reference).orElseThrow();
        assertEquals(ReviewOutcome.REJECTED, assessments.findByTransactionId(original.getId()).orElseThrow().getReviewOutcome());
    }

    @Test
    void onlyAdminsResolveAndOnlyHeldTransfers() throws Exception {
        String reference = holdTwelveThousand();

        resolve(asha, reference, "approve").andExpect(status().isForbidden());   // USER: stopped by the filter chain
        resolve(admin, "KSH-does-not-exist", "approve").andExpect(status().isNotFound())
                .andExpect(jsonPath("$.code").value("TRANSACTION_NOT_FOUND"));

        String completed = JsonPath.read(mockMvc.perform(post("/api/transfers")
                        .header("Authorization", "Bearer " + jwtService.issue(asha))
                        .header("Idempotency-Key", UUID.randomUUID().toString()).contentType(MediaType.APPLICATION_JSON)
                        .content("{\"recipientEmail\":\"" + ravi.getEmail() + "\",\"amount\":100.00}"))
                .andExpect(status().isCreated()).andReturn().getResponse().getContentAsString(), "$.reference");
        resolve(admin, completed, "reject").andExpect(status().isConflict()); // never held: nothing to resolve
        assertEquals(0, balance(wallet(asha)).compareTo(new BigDecimal("37900.00")));
    }
}
