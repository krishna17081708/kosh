package com.kosh.wallet;

import com.kosh.TestcontainersConfig;
import org.springframework.context.annotation.Import;
import com.kosh.ConcurrentRun;
import com.kosh.TestData;
import com.kosh.account.Account;
import com.kosh.account.AccountLocker;
import com.kosh.account.AccountRepository;
import com.kosh.account.SystemAccounts;
import com.kosh.auth.AuthService;
import com.kosh.auth.RegisterRequest;
import com.kosh.common.ApiException;
import com.kosh.ledger.LedgerEntryRepository;
import com.kosh.ledger.LedgerService;
import com.kosh.ledger.LedgerTransaction;
import com.kosh.ledger.LedgerTransactionRepository;
import com.kosh.ledger.Leg;
import com.kosh.ledger.TransactionStatus;
import com.kosh.ledger.TransactionType;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.transaction.support.TransactionTemplate;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * NOT @Transactional on purpose: each top-up must commit in its own transaction on its own thread, exactly
 * like real concurrent requests. (A test transaction would put everything on one connection and prove nothing.)
 * The data is committed to the throwaway Testcontainers MySQL, which is discarded after the test run.
 */
@Import(TestcontainersConfig.class) // throwaway MySQL in Docker
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.NONE)
class TopUpConcurrencyTest {

    @Autowired private TopUpService topUpService;
    @Autowired private AuthService authService;
    @Autowired private AccountRepository accounts;
    @Autowired private LedgerEntryRepository entries;
    @Autowired private LedgerTransactionRepository transactions;
    @Autowired private SystemAccounts system;
    @Autowired private AccountLocker locker;
    @Autowired private LedgerService ledger;
    @Autowired private TransactionTemplate tx;

    private Long newUser() {
        return authService.register(new RegisterRequest("Load Test", TestData.uniqueEmail("load"), "correct-horse-42")).getId();
    }


    @Test
    void twentySimultaneousTopUpsLoseNoMoney() throws Exception {
        Long userId = newUser();
        Long walletId = accounts.findWalletIdByUserId(userId).orElseThrow();

        List<Object> results = ConcurrentRun.together(20, () -> topUpService.topUp(userId, UUID.randomUUID().toString(), new BigDecimal("100.00")));

        assertTrue(results.stream().allMatch(r -> r instanceof TopUpResponse), "all 20 must succeed: " + results);
        BigDecimal balance = accounts.findById(walletId).orElseThrow().getBalance();
        assertEquals(0, balance.compareTo(new BigDecimal("2000.00")), "lost update: balance is " + balance);
        // Invariant 2: the cached balance equals the sum of the account's entries.
        assertEquals(0, entries.sumByAccount(walletId).compareTo(balance));
    }

    @Test
    void simultaneousTopUpsCannotBeatTheDailyLimit() throws Exception {
        Long userId = newUser();
        Long walletId = accounts.findWalletIdByUserId(userId).orElseThrow();

        // 3 × ₹50,000 at once against a ₹1,00,000 daily limit: exactly 2 may succeed.
        List<Object> results = ConcurrentRun.together(3, () -> topUpService.topUp(userId, UUID.randomUUID().toString(), new BigDecimal("50000.00")));

        long ok = results.stream().filter(r -> r instanceof TopUpResponse).count();
        long refused = results.stream()
                .filter(r -> r instanceof ApiException e && e.getCode().equals("TOPUP_LIMIT_EXCEEDED")).count();
        assertEquals(2, ok, "results: " + results);
        assertEquals(1, refused, "results: " + results);
        assertEquals(0, accounts.findById(walletId).orElseThrow().getBalance().compareTo(new BigDecimal("100000.00")));
    }

    @Test
    void sameKeyTenTimesAtOnceAddsMoneyOnceAndAllGetTheSameAnswer() throws Exception {
        Long userId = newUser();
        Long walletId = accounts.findWalletIdByUserId(userId).orElseThrow();
        String key = UUID.randomUUID().toString();

        List<Object> results = ConcurrentRun.together(10, () -> topUpService.topUp(userId, key, new BigDecimal("500.00")));

        // No facade: the lookup runs after the wallet lock, so the 9 losers queue and then find the winner's row.
        assertTrue(results.stream().allMatch(r -> r instanceof TopUpResponse), "all must succeed: " + results);
        assertEquals(1, results.stream().map(r -> ((TopUpResponse) r).reference()).distinct().count(), "one reference");
        BigDecimal balance = accounts.findById(walletId).orElseThrow().getBalance();
        assertEquals(0, balance.compareTo(new BigDecimal("500.00")), "money added more than once: " + balance);
        assertEquals(0, entries.sumByAccount(walletId).compareTo(balance)); // invariant 2
        assertEquals(0, entries.sumAll().signum());                         // invariant 1
    }

    @Test
    void postingThatFailsHalfwayLeavesNothingBehind() {
        Long walletId = accounts.findWalletIdByUserId(newUser()).orElseThrow();
        Long fundingId = system.fundingAccountId();
        BigDecimal fundingBefore = accounts.findById(fundingId).orElseThrow().getBalance();
        String reference = "KSH-" + UUID.randomUUID();
        BigDecimal amount = new BigDecimal("500.00");

        // Legs balance, but the 2nd overdraws an empty wallet. By then the transaction row, the funding
        // entry and the funding balance change have all been made inside the transaction.
        assertThrows(IllegalStateException.class, () -> tx.executeWithoutResult(status -> {
            Map<Long, Account> locked = locker.lock(List.of(walletId, fundingId));
            LedgerTransaction t = new LedgerTransaction(reference, null, TransactionType.TOPUP,
                    TransactionStatus.COMPLETED, amount, walletId, fundingId, Instant.now());
            ledger.post(t, List.of(Leg.credit(fundingId, amount), Leg.debit(walletId, amount)), locked);
        }));

        assertTrue(transactions.findByReference(reference).isEmpty(), "transaction row must be rolled back");
        assertEquals(0, accounts.findById(fundingId).orElseThrow().getBalance().compareTo(fundingBefore));
        assertEquals(0, accounts.findById(walletId).orElseThrow().getBalance().signum());
        assertEquals(0, entries.sumByAccount(walletId).signum());
    }
}
