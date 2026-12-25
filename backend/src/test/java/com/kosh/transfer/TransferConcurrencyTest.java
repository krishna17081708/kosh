package com.kosh.transfer;

import com.kosh.ConcurrentRun;
import com.kosh.TestData;
import com.kosh.TestcontainersConfig;
import com.kosh.account.AccountLocker;
import com.kosh.account.AccountRepository;
import com.kosh.account.SystemAccounts;
import com.kosh.auth.AuthService;
import com.kosh.auth.RegisterRequest;
import com.kosh.common.ApiException;
import com.kosh.ledger.LedgerEntryRepository;
import com.kosh.ledger.LedgerService;
import com.kosh.ledger.LedgerTransaction;
import com.kosh.ledger.Leg;
import com.kosh.ledger.TransactionStatus;
import com.kosh.ledger.TransactionType;
import com.kosh.user.User;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;
import org.springframework.dao.CannotAcquireLockException;
import org.springframework.transaction.support.TransactionTemplate;

import java.math.BigDecimal;
import java.sql.SQLException;
import java.time.Instant;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicInteger;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** NOT @Transactional: every request commits on its own thread and connection, like real traffic. */
@Import(TestcontainersConfig.class)
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.NONE)
class TransferConcurrencyTest {

    @Autowired private TransferFacade facade;
    @Autowired private AuthService authService;
    @Autowired private AccountRepository accounts;
    @Autowired private AccountLocker locker;
    @Autowired private SystemAccounts system;
    @Autowired private LedgerService ledger;
    @Autowired private TransactionTemplate tx;
    @Autowired private LedgerEntryRepository entries;

    private User newUser(String name) {
        return authService.register(new RegisterRequest(name, TestData.uniqueEmail(name.toLowerCase()), "correct-horse-42"));
    }

    private void fund(User user, String amount) {
        Long walletId = accounts.findWalletIdByUserId(user.getId()).orElseThrow();
        Long fundingId = system.fundingAccountId();
        BigDecimal value = new BigDecimal(amount);
        tx.executeWithoutResult(status -> ledger.post(
                new LedgerTransaction("KSH-" + UUID.randomUUID(), null, TransactionType.TOPUP,
                        TransactionStatus.COMPLETED, value, fundingId, walletId, Instant.now()),
                List.of(Leg.debit(fundingId, value), Leg.credit(walletId, value)),
                locker.lock(List.of(walletId, fundingId))));
    }

    private BigDecimal balance(User user) {
        return accounts.findByUserId(user.getId()).orElseThrow().getBalance();
    }

    @Test
    void sameKeySentTwiceAtTheSameInstantMovesMoneyOnceAndBothGetTheSameAnswer() throws Exception {
        User asha = newUser("Asha");
        User ravi = newUser("Ravi");
        fund(asha, "1000.00");
        String key = UUID.randomUUID().toString();
        TransferRequest request = new TransferRequest(ravi.getEmail(), new BigDecimal("300.00"), "rent share");

        List<Object> results = ConcurrentRun.together(2, () -> facade.transfer(asha.getId(), key, request));

        assertTrue(results.stream().allMatch(r -> r instanceof TransferResponse), "both must succeed: " + results);
        TransferResponse first = (TransferResponse) results.get(0);
        TransferResponse second = (TransferResponse) results.get(1);
        assertEquals(first.reference(), second.reference(), "the loser must replay the winner's transfer");
        assertEquals(0, balance(asha).compareTo(new BigDecimal("700.00")), "money moved twice");
        assertEquals(0, balance(ravi).compareTo(new BigDecimal("300.00")));
    }

    @Test
    void onlyMysqlDeadlocksAreRetried() {
        var deadlock = new CannotAcquireLockException("x", new SQLException("Deadlock found", "40001", 1213));
        var lockTimeout = new CannotAcquireLockException("x", new SQLException("Lock wait timeout", "HY000", 1205));

        assertTrue(TransferFacade.isDeadlock(deadlock));
        assertFalse(TransferFacade.isDeadlock(lockTimeout), "a lock wait timeout must not be retried");
    }

    /** Balance = sum of its entries (invariant 2), and all entries in the database sum to zero (invariant 1). */
    private void assertLedgerConsistent(User... users) {
        for (User u : users) {
            Long walletId = accounts.findWalletIdByUserId(u.getId()).orElseThrow();
            assertEquals(0, entries.sumByAccount(walletId).compareTo(balance(u)), "balance drifted from entries");
        }
        assertEquals(0, entries.sumAll().signum(), "all ledger entries must sum to zero");
    }

    @Test
    void fiftyParallelTransfersFromOneWalletNeverOverdraw() throws Exception {
        User asha = newUser("Asha");
        User ravi = newUser("Ravi");
        fund(asha, "1000.00");

        // 50 × ₹30 = ₹1,500 requested from ₹1,000: exactly 33 fit (₹990), 17 must be refused.
        List<Object> results = ConcurrentRun.together(50, () -> facade.transfer(asha.getId(), UUID.randomUUID().toString(),
                new TransferRequest(ravi.getEmail(), new BigDecimal("30.00"), null)));

        long ok = results.stream().filter(r -> r instanceof TransferResponse).count();
        long insufficient = results.stream()
                .filter(r -> r instanceof ApiException e && e.getCode().equals("INSUFFICIENT_BALANCE")).count();
        assertEquals(33, ok, "results: " + results);
        assertEquals(17, insufficient, "every failure must be a clean INSUFFICIENT_BALANCE: " + results);
        assertEquals(0, balance(asha).compareTo(new BigDecimal("10.00")));
        assertEquals(0, balance(ravi).compareTo(new BigDecimal("990.00")));
        assertLedgerConsistent(asha, ravi);
    }

    @Test
    void opposingTransfersInParallelDoNotFail() throws Exception {
        User asha = newUser("Asha");
        User ravi = newUser("Ravi");
        fund(asha, "1000.00");
        fund(ravi, "1000.00");
        AtomicInteger turn = new AtomicInteger();

        // 20 requests at once: half Asha→Ravi, half Ravi→Asha. Without the global lock order (D1), these lock the
        // same two rows in opposite orders: the textbook deadlock.
        List<Object> results = ConcurrentRun.together(20, () -> turn.getAndIncrement() % 2 == 0
                ? facade.transfer(asha.getId(), UUID.randomUUID().toString(),
                        new TransferRequest(ravi.getEmail(), new BigDecimal("10.00"), null))
                : facade.transfer(ravi.getId(), UUID.randomUUID().toString(),
                        new TransferRequest(asha.getEmail(), new BigDecimal("10.00"), null)));

        assertTrue(results.stream().allMatch(r -> r instanceof TransferResponse), "results: " + results);
        assertEquals(0, balance(asha).compareTo(new BigDecimal("1000.00")));
        assertEquals(0, balance(ravi).compareTo(new BigDecimal("1000.00")));
        assertLedgerConsistent(asha, ravi);
    }
}
