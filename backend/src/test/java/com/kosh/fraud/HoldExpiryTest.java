package com.kosh.fraud;

import com.kosh.TestClock;
import com.kosh.TestData;
import com.kosh.TestcontainersConfig;
import com.kosh.account.AccountLocker;
import com.kosh.account.AccountRepository;
import com.kosh.account.SystemAccounts;
import com.kosh.auth.AuthService;
import com.kosh.auth.RegisterRequest;
import com.kosh.ledger.LedgerService;
import com.kosh.ledger.LedgerTransaction;
import com.kosh.ledger.LedgerTransactionRepository;
import com.kosh.ledger.Leg;
import com.kosh.ledger.TransactionStatus;
import com.kosh.ledger.TransactionType;
import com.kosh.transfer.TransferFacade;
import com.kosh.transfer.TransferRequest;
import com.kosh.transfer.TransferResponse;
import com.kosh.user.User;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.time.Duration;
import java.util.List;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;

/** HoldExpiryJob (PLAN §6, D12), called directly with the test clock moved forward. */
@Import(TestcontainersConfig.class)
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.NONE)
@Transactional
class HoldExpiryTest {

    @Autowired private HoldExpiryJob job;
    @Autowired private TestClock clock;
    @Autowired private TransferFacade facade;
    @Autowired private AuthService authService;
    @Autowired private AccountRepository accounts;
    @Autowired private AccountLocker locker;
    @Autowired private SystemAccounts system;
    @Autowired private LedgerService ledger;
    @Autowired private LedgerTransactionRepository transactions;
    @Autowired private FraudAssessmentRepository assessments;

    /** The clock is shared with every test class in this cached Spring context: always put it back. */
    @AfterEach
    void resetClock() {
        clock.reset();
    }

    private User newUser(String name) {
        return authService.register(new RegisterRequest(name, TestData.uniqueEmail(name.toLowerCase()), "correct-horse-42"));
    }

    private BigDecimal balance(User u) {
        return accounts.findByUserId(u.getId()).orElseThrow().getBalance();
    }

    @Test
    void anUnreviewedHoldIsRefundedAfter48HoursNotBefore() {
        User asha = newUser("Asha");
        User ravi = newUser("Ravi");
        Long walletId = accounts.findWalletIdByUserId(asha.getId()).orElseThrow();
        Long fundingId = system.fundingAccountId();
        BigDecimal fifty = new BigDecimal("50000.00");
        ledger.post(new LedgerTransaction("KSH-" + UUID.randomUUID(), null, TransactionType.TOPUP,
                        TransactionStatus.COMPLETED, fifty, fundingId, walletId, clock.instant()),
                List.of(Leg.debit(fundingId, fifty), Leg.credit(walletId, fifty)), locker.lock(List.of(walletId, fundingId)));
        TransferResponse held = facade.transfer(asha.getId(), UUID.randomUUID().toString(),
                new TransferRequest(ravi.getEmail(), new BigDecimal("12000.00"), null));
        assertEquals(TransactionStatus.PENDING_REVIEW, held.status());

        clock.advance(Duration.ofHours(47).plusMinutes(59));
        job.expireDueHolds();
        LedgerTransaction original = transactions.findByReference(held.reference()).orElseThrow();
        assertEquals(TransactionStatus.PENDING_REVIEW, original.getStatus(), "47 h 59 min: not yet");

        clock.advance(Duration.ofMinutes(2));
        job.expireDueHolds();

        assertEquals(TransactionStatus.REJECTED, original.getStatus(), "48 h 01 min: refunded, never auto-approved");
        assertEquals(0, balance(asha).compareTo(fifty), "the money is back with the sender");
        assertEquals(0, balance(ravi).signum());
        FraudAssessment a = assessments.findByTransactionId(original.getId()).orElseThrow();
        assertEquals(ReviewOutcome.EXPIRED, a.getReviewOutcome());
        assertEquals(ReviewerType.SYSTEM, a.getReviewedByType());
        assertNull(a.getReviewedBy(), "no person reviewed it");
    }
}
