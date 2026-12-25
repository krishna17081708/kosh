package com.kosh.fraud;

import com.kosh.ConcurrentRun;
import com.kosh.TestData;
import com.kosh.TestcontainersConfig;
import com.kosh.account.AccountLocker;
import com.kosh.account.AccountRepository;
import com.kosh.account.SystemAccounts;
import com.kosh.auth.AuthService;
import com.kosh.auth.RegisterRequest;
import com.kosh.common.ApiException;
import com.kosh.fraud.HoldReviewService.HoldResolution;
import com.kosh.ledger.LedgerEntryRepository;
import com.kosh.ledger.LedgerService;
import com.kosh.ledger.LedgerTransaction;
import com.kosh.ledger.Leg;
import com.kosh.ledger.TransactionStatus;
import com.kosh.ledger.TransactionType;
import com.kosh.transfer.TransferFacade;
import com.kosh.transfer.TransferRequest;
import com.kosh.transfer.TransferResponse;
import com.kosh.user.Role;
import com.kosh.user.User;
import com.kosh.user.UserRepository;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;
import org.springframework.transaction.support.TransactionTemplate;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicInteger;

import static org.junit.jupiter.api.Assertions.assertEquals;

/** NOT @Transactional: each resolver commits on its own thread and connection, like two real admins. */
@Import(TestcontainersConfig.class)
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.NONE)
class HoldConcurrencyTest {

    @Autowired private HoldReviewService holds;
    @Autowired private TransferFacade facade;
    @Autowired private AuthService authService;
    @Autowired private UserRepository users;
    @Autowired private AccountRepository accounts;
    @Autowired private AccountLocker locker;
    @Autowired private SystemAccounts system;
    @Autowired private LedgerService ledger;
    @Autowired private TransactionTemplate tx;
    @Autowired private LedgerEntryRepository entries;

    private User asha;
    private User ravi;
    private Long adminId;

    private BigDecimal balance(User u) {
        return accounts.findByUserId(u.getId()).orElseThrow().getBalance();
    }

    /** A committed hold of ₹12,000 from Asha (₹50,000) to Ravi. */
    private String committedHold() {
        asha = authService.register(new RegisterRequest("Asha", TestData.uniqueEmail("asha"), "correct-horse-42"));
        ravi = authService.register(new RegisterRequest("Ravi", TestData.uniqueEmail("ravi"), "correct-horse-42"));
        adminId = users.save(new User("Kosh Admin", TestData.uniqueEmail("admin"), "unused", Role.ADMIN, Instant.now())).getId();
        Long walletId = accounts.findWalletIdByUserId(asha.getId()).orElseThrow();
        Long fundingId = system.fundingAccountId();
        BigDecimal fifty = new BigDecimal("50000.00");
        tx.executeWithoutResult(s -> ledger.post(new LedgerTransaction("KSH-" + UUID.randomUUID(), null,
                        TransactionType.TOPUP, TransactionStatus.COMPLETED, fifty, fundingId, walletId, Instant.now()),
                List.of(Leg.debit(fundingId, fifty), Leg.credit(walletId, fifty)), locker.lock(List.of(walletId, fundingId))));

        TransferResponse held = facade.transfer(asha.getId(), UUID.randomUUID().toString(),
                new TransferRequest(ravi.getEmail(), new BigDecimal("12000.00"), null));
        assertEquals(TransactionStatus.PENDING_REVIEW, held.status());
        return held.reference();
    }

    private static long count(List<Object> results, Class<?> type) {
        return results.stream().filter(type::isInstance).count();
    }

    @Test
    void twoAdminsApprovingAtTheSameInstantReleaseTheMoneyOnce() throws Exception {
        String reference = committedHold();

        List<Object> results = ConcurrentRun.together(2,
                () -> holds.resolve(reference, ReviewOutcome.APPROVED, ReviewerType.ADMIN, adminId));

        assertEquals(1, count(results, HoldResolution.class), "results: " + results);
        assertEquals(1, results.stream().filter(r -> r instanceof ApiException e
                && e.getCode().equals("ALREADY_RESOLVED")).count(), "the loser must get a clean 409: " + results);
        assertEquals(0, balance(ravi).compareTo(new BigDecimal("12000.00")), "released twice?");
    }

    @Test
    void approveAndRejectRacingEndWithExactlyOneOutcome() throws Exception {
        String reference = committedHold();
        AtomicInteger turn = new AtomicInteger();

        List<Object> results = ConcurrentRun.together(2, () -> holds.resolve(reference,
                turn.getAndIncrement() == 0 ? ReviewOutcome.APPROVED : ReviewOutcome.REJECTED, ReviewerType.ADMIN, adminId));

        assertEquals(1, count(results, HoldResolution.class), "results: " + results);
        // Whichever won, the ₹12,000 exists exactly once: with Ravi (approved) or back with Asha (rejected).
        assertEquals(0, balance(asha).add(balance(ravi)).compareTo(new BigDecimal("50000.00")),
                "asha " + balance(asha) + " + ravi " + balance(ravi));
    }

    @Test
    void adminApproveAndTheExpiryJobRacingResolveTheHoldOnce() throws Exception {
        String reference = committedHold();
        AtomicInteger turn = new AtomicInteger();

        // What HoldExpiryJob does for each due hold, at the same instant as an admin's approve.
        List<Object> results = ConcurrentRun.together(2, () -> turn.getAndIncrement() == 0
                ? holds.resolve(reference, ReviewOutcome.APPROVED, ReviewerType.ADMIN, adminId)
                : holds.resolve(reference, ReviewOutcome.EXPIRED, ReviewerType.SYSTEM, null));

        assertEquals(1, count(results, HoldResolution.class), "results: " + results);
        assertEquals(1, results.stream().filter(r -> r instanceof ApiException e
                && e.getCode().equals("ALREADY_RESOLVED")).count(), "results: " + results);
        assertEquals(0, balance(asha).add(balance(ravi)).compareTo(new BigDecimal("50000.00")));
    }

    private User fundedUser(String name, String amount) {
        User u = authService.register(new RegisterRequest(name, TestData.uniqueEmail(name.toLowerCase()), "correct-horse-42"));
        Long walletId = accounts.findWalletIdByUserId(u.getId()).orElseThrow();
        Long fundingId = system.fundingAccountId();
        BigDecimal value = new BigDecimal(amount);
        tx.executeWithoutResult(s -> ledger.post(new LedgerTransaction("KSH-" + UUID.randomUUID(), null,
                        TransactionType.TOPUP, TransactionStatus.COMPLETED, value, fundingId, walletId, Instant.now()),
                List.of(Leg.debit(fundingId, value), Leg.credit(walletId, value)), locker.lock(List.of(walletId, fundingId))));
        return u;
    }

    private TransferResponse holdTo(User from, User to) {
        TransferResponse r = facade.transfer(from.getId(), UUID.randomUUID().toString(),
                new TransferRequest(to.getEmail(), new BigDecimal("12000.00"), null));
        assertEquals(TransactionStatus.PENDING_REVIEW, r.status(), "setup: NEW_ACCOUNT + NEW_RECIPIENT_LARGE = 45");
        return r;
    }

    /**
     * PLAN §12: "transfer-to-R gets REVIEW while a hold to R is approved → no deadlock". Both touch the same two
     * rows: R's wallet and SYSTEM_HOLD. The new hold takes [Asha, R] → HOLD; the approve takes R → HOLD. Same
     * relative order (wallets before system accounts, D1), so no cycle can form however they interleave.
     */
    @Test
    void newHoldsToRAndApprovalsOfHoldsToRInParallelAllSucceed() throws Exception {
        User r = authService.register(new RegisterRequest("Rita", TestData.uniqueEmail("rita"), "correct-horse-42"));
        User xavi = fundedUser("Xavi", "100000.00");
        User asha = fundedUser("Asha", "100000.00");
        adminId = users.save(new User("Kosh Admin", TestData.uniqueEmail("admin"), "unused", Role.ADMIN, Instant.now())).getId();
        List<String> existingHolds = new java.util.ArrayList<>();
        for (int i = 0; i < 5; i++) existingHolds.add(holdTo(xavi, r).reference()); // 5 attempts: no HIGH_VELOCITY yet
        AtomicInteger turn = new AtomicInteger();

        // 10 at once: 5 approvals of Xavi's holds to Rita, 5 new ₹12,000 transfers Asha → Rita (each held).
        List<Object> results = ConcurrentRun.together(10, () -> {
            int i = turn.getAndIncrement();
            return i < 5
                    ? holds.resolve(existingHolds.get(i), ReviewOutcome.APPROVED, ReviewerType.ADMIN, adminId)
                    : facade.transfer(asha.getId(), UUID.randomUUID().toString(),
                            new TransferRequest(r.getEmail(), new BigDecimal("12000.00"), null));
        });

        assertEquals(5, count(results, HoldResolution.class), "every approve must succeed: " + results);
        assertEquals(5, results.stream().filter(x -> x instanceof TransferResponse t
                && t.status() == TransactionStatus.PENDING_REVIEW).count(), "every new hold must succeed: " + results);
        assertEquals(0, balance(r).compareTo(new BigDecimal("60000.00")), "Rita gets the 5 approved holds only");
        assertEquals(0, balance(asha).compareTo(new BigDecimal("40000.00")), "Asha's 5 × ₹12,000 are on hold");
        for (User u : List.of(r, xavi, asha)) {
            Long walletId = accounts.findWalletIdByUserId(u.getId()).orElseThrow();
            assertEquals(0, entries.sumByAccount(walletId).compareTo(balance(u)), "balance drifted from entries");
        }
        assertEquals(0, entries.sumAll().signum(), "all ledger entries must sum to zero");
    }
}
