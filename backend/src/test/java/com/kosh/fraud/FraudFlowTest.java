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
import com.kosh.user.User;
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
import java.time.ZonedDateTime;
import java.util.List;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * The three fraud outcomes end to end (PLAN §5, §7, D8, D18, D19), plus the counting table (D9).
 * Every test user is brand new, so NEW_ACCOUNT (20) fires for any amount over ₹5,000; the clock is ~noon Kolkata
 * (TestcontainersConfig), so ODD_HOURS never fires.
 */
@Import(TestcontainersConfig.class)
@SpringBootTest
@AutoConfigureMockMvc
@Transactional
class FraudFlowTest {

    @Autowired private MockMvc mockMvc;
    @Autowired private AuthService authService;
    @Autowired private JwtService jwtService;
    @Autowired private AccountRepository accounts;
    @Autowired private AccountLocker locker;
    @Autowired private SystemAccounts system;
    @Autowired private LedgerService ledger;
    @Autowired private LedgerTransactionRepository transactions;
    @Autowired private LedgerEntryRepository entries;
    @Autowired private FraudAssessmentRepository assessments;
    @Autowired private FraudContextBuilder contextBuilder;
    @Autowired private Clock clock;

    private User newUser(String name) {
        return authService.register(new RegisterRequest(name, TestData.uniqueEmail(name.toLowerCase()), "correct-horse-42"));
    }

    private Long wallet(User user) {
        return accounts.findWalletIdByUserId(user.getId()).orElseThrow();
    }

    private void fund(User user, String amount) {
        Long walletId = wallet(user);
        Long fundingId = system.fundingAccountId();
        BigDecimal value = new BigDecimal(amount);
        ledger.post(new LedgerTransaction("KSH-" + UUID.randomUUID(), null, TransactionType.TOPUP,
                        TransactionStatus.COMPLETED, value, fundingId, walletId, clock.instant()),
                List.of(Leg.debit(fundingId, value), Leg.credit(walletId, value)),
                locker.lock(List.of(walletId, fundingId)));
    }

    private ResultActions send(User from, String key, User to, String amount) throws Exception {
        return mockMvc.perform(post("/api/transfers").header("Authorization", "Bearer " + jwtService.issue(from))
                .header("Idempotency-Key", key).contentType(MediaType.APPLICATION_JSON)
                .content("""
                        {"recipientEmail":"%s","amount":%s}""".formatted(to.getEmail(), amount)));
    }

    private BigDecimal balance(Long accountId) {
        return accounts.findById(accountId).orElseThrow().getBalance();
    }

    private FraudAssessment assessmentOf(String json) {
        Long txId = transactions.findByReference(JsonPath.read(json, "$.reference")).orElseThrow().getId();
        return assessments.findByTransactionId(txId).orElseThrow();
    }

    @Test
    void smallTransferIsAllowedWith201AndAssessedAtScoreZero() throws Exception {
        User asha = newUser("Asha");
        User ravi = newUser("Ravi");
        fund(asha, "1000.00");

        String json = send(asha, UUID.randomUUID().toString(), ravi, "300.00")
                .andExpect(status().isCreated()).andExpect(jsonPath("$.status").value("COMPLETED"))
                .andReturn().getResponse().getContentAsString();

        FraudAssessment a = assessmentOf(json);
        assertEquals(FraudDecision.ALLOW, a.getDecision());
        assertEquals(0, a.getScore());
        assertEquals(0, balance(wallet(ravi)).compareTo(new BigDecimal("300.00")));
    }

    @Test
    void reviewHoldsTheMoneyWith202AndTheRecipientGetsNothingYet() throws Exception {
        User asha = newUser("Asha");
        User ravi = newUser("Ravi");
        fund(asha, "50000.00");
        Long holdId = system.holdAccountId();
        BigDecimal holdBefore = balance(holdId);
        String key = UUID.randomUUID().toString();

        // NEW_ACCOUNT 20 + NEW_RECIPIENT_LARGE 25 = 45 → REVIEW (40–69).
        String json = send(asha, key, ravi, "12000.00")
                .andExpect(status().isAccepted()).andExpect(jsonPath("$.status").value("PENDING_REVIEW"))
                .andReturn().getResponse().getContentAsString();

        assertEquals(0, balance(wallet(asha)).compareTo(new BigDecimal("38000.00")));
        assertEquals(0, balance(wallet(ravi)).signum(), "the receiver sees nothing until approval (D14)");
        assertEquals(0, balance(holdId).subtract(holdBefore).compareTo(new BigDecimal("12000.00")));
        FraudAssessment a = assessmentOf(json);
        assertEquals(45, a.getScore());
        assertEquals(List.of("NEW_ACCOUNT", "NEW_RECIPIENT_LARGE"),
                a.getTriggeredRules().stream().map(TriggeredRule::rule).sorted().toList());
        Long txId = a.getTransactionId();
        assertEquals(0, entries.findByTransactionId(txId).stream().map(LedgerEntry::getAmount)
                .reduce(BigDecimal.ZERO, BigDecimal::add).signum(), "hold entries must sum to zero");

        // A retry gets the original 202 and body; no second hold.
        String retry = send(asha, key, ravi, "12000").andExpect(status().isAccepted())
                .andReturn().getResponse().getContentAsString();
        assertEquals(json, retry);
        assertEquals(0, balance(wallet(asha)).compareTo(new BigDecimal("38000.00")));
    }

    @Test
    void blockIs422WithAGenericMessageIsStoredAndMovesNoMoney() throws Exception {
        User asha = newUser("Asha");
        User ravi = newUser("Ravi");
        fund(asha, "26000.00");
        String key = UUID.randomUUID().toString();

        // LARGE_AMOUNT 35 (no history, > ₹20,000) + NEW_RECIPIENT_LARGE 25 + NEW_ACCOUNT 20 + BALANCE_DRAIN 15 = 95.
        String json = send(asha, key, ravi, "25000.00")
                .andExpect(status().isUnprocessableContent())
                .andExpect(jsonPath("$.code").value("TRANSFER_BLOCKED"))
                .andReturn().getResponse().getContentAsString();

        // No rule names, score or points in the body. (Not a check for "95": the random reference may contain it.)
        assertFalse(json.contains("LARGE_AMOUNT") || json.contains("score") || json.contains("points")
                || json.contains("rule"), "rule details are admin-only (D18): " + json);
        assertEquals(0, balance(wallet(asha)).compareTo(new BigDecimal("26000.00")), "no money moves on BLOCK");
        assertEquals(0, balance(wallet(ravi)).signum());

        LedgerTransaction stored = transactions.findByReference(JsonPath.read(json, "$.reference")).orElseThrow();
        assertEquals(TransactionStatus.BLOCKED, stored.getStatus(), "a block is stored: it feeds fraud history (D8)");
        assertTrue(entries.findByTransactionId(stored.getId()).isEmpty(), "and has no ledger entries");
        assertEquals(95, assessmentOf(json).getScore());

        String retry = send(asha, key, ravi, "25000.00").andExpect(status().isUnprocessableContent())
                .andReturn().getResponse().getContentAsString();
        assertEquals(json, retry, "a replay of a block is the same 422 body (D7)");
    }

    @Test
    void countingTableBlockedAttemptsCountForVelocityButNotForTheAverage() {
        User asha = newUser("Asha");
        User r1 = newUser("Rone");
        User r2 = newUser("Rtwo");
        User r3 = newUser("Rthree");
        User r4 = newUser("Rfour");
        User r5 = newUser("Rfive");
        Long from = wallet(asha);
        // History, stored directly (as TransferService would): 3 completed ₹100 to r1, then one each of
        // BLOCKED ₹49,000 → r2, REJECTED → r3, PENDING_REVIEW → r4.
        for (int i = 0; i < 3; i++) history(from, wallet(r1), TransactionStatus.COMPLETED, "100.00");
        history(from, wallet(r2), TransactionStatus.BLOCKED, "49000.00");
        history(from, wallet(r3), TransactionStatus.REJECTED, "700.00");
        history(from, wallet(r4), TransactionStatus.PENDING_REVIEW, "800.00");

        FraudContext toNew = contextBuilder.build(accounts.findById(from).orElseThrow(), wallet(r5),
                new BigDecimal("600.00"), ZonedDateTime.now(clock));
        FraudContext toBlocked = contextBuilder.build(accounts.findById(from).orElseThrow(), wallet(r2),
                new BigDecimal("600.00"), ZonedDateTime.now(clock));

        assertEquals(3, toNew.completedCount(), "only COMPLETED counts toward the average");
        assertEquals(0, toNew.completedTotal().compareTo(new BigDecimal("300.00")), "the ₹49,000 block must not raise it");
        assertEquals(6, toNew.attemptsLast10Minutes(), "every stored attempt counts toward velocity");
        assertEquals(5, toNew.recipientsLastHour(), "r1..r4 plus this one");
        assertEquals(4, toBlocked.recipientsLastHour(), "a repeat recipient is not counted twice");
        assertTrue(contextBuilder.build(accounts.findById(from).orElseThrow(), wallet(r1), BigDecimal.TEN,
                ZonedDateTime.now(clock)).sentToRecipientBefore());
        assertFalse(toBlocked.sentToRecipientBefore(), "a blocked transfer doesn't make a recipient 'known'");
    }

    private void history(Long from, Long to, TransactionStatus status, String amount) {
        transactions.save(new LedgerTransaction("KSH-" + UUID.randomUUID(), null, TransactionType.TRANSFER, status,
                new BigDecimal(amount), from, to, clock.instant()));
    }
}
