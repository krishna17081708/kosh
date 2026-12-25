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
}
