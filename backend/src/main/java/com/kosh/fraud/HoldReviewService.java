package com.kosh.fraud;

import com.kosh.account.Account;
import com.kosh.account.AccountLocker;
import com.kosh.account.AccountStatus;
import com.kosh.account.SystemAccounts;
import com.kosh.common.ApiException;
import com.kosh.ledger.LedgerService;
import com.kosh.ledger.LedgerTransaction;
import com.kosh.ledger.LedgerTransactionRepository;
import com.kosh.ledger.Leg;
import com.kosh.ledger.TransactionStatus;
import com.kosh.ledger.TransactionType;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.time.Clock;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * Resolves a held transfer exactly once (PLAN §6 "Hold resolution", D3, D12, D13).
 *
 *   APPROVE:          new HOLD_RELEASE tx  HOLD −X, receiver +X   original → COMPLETED
 *   REJECT / EXPIRE:  new HOLD_REFUND tx   HOLD −X, sender   +X   original → REJECTED
 *
 * The original row is never rewritten except its status (forward only) and resolved_at; the money moves in a NEW
 * transaction linked by related_transaction_id, so the ledger reads as a history: held, then released or refunded.
 */
@Service
public class HoldReviewService {

    private final LedgerTransactionRepository transactions;
    private final FraudAssessmentRepository assessments;
    private final AccountLocker locker;
    private final SystemAccounts systemAccounts;
    private final LedgerService ledger;
    private final Clock clock;

    public HoldReviewService(LedgerTransactionRepository transactions, FraudAssessmentRepository assessments,
                             AccountLocker locker, SystemAccounts systemAccounts, LedgerService ledger, Clock clock) {
        this.transactions = transactions;
        this.assessments = assessments;
        this.locker = locker;
        this.systemAccounts = systemAccounts;
        this.ledger = ledger;
        this.clock = clock;
    }

    /** @param reviewerId the admin's user id; null when reviewerType is SYSTEM (the expiry job, milestone 6). */
    @Transactional
    public HoldResolution resolve(String reference, ReviewOutcome outcome, ReviewerType reviewerType, Long reviewerId) {
        // 1. Lock the ORIGINAL transaction row first. This is the serialisation point for "resolve once": a second
        //    resolver waits here, then reads the committed status below and stops.
        LedgerTransaction original = transactions.findByReferenceForUpdate(reference)
                .orElseThrow(() -> new ApiException("TRANSACTION_NOT_FOUND", HttpStatus.NOT_FOUND, "No such transaction"));

        // 2. Check-then-act, safe because we hold the row lock (same pattern as balances in milestone 3).
        if (original.getType() != TransactionType.TRANSFER || original.getStatus() != TransactionStatus.PENDING_REVIEW) {
            throw new ApiException("ALREADY_RESOLVED", HttpStatus.CONFLICT,
                    "This transfer is not waiting for review (status " + original.getStatus() + ")");
        }

        // 3. Lock the one wallet involved, then SYSTEM_HOLD: wallets before system accounts, the global order (D1).
        //    A transfer that is posting a NEW hold locks wallets → HOLD too, so the two can't deadlock.
        boolean approve = outcome == ReviewOutcome.APPROVED;
        Long walletId = approve ? original.getToAccountId() : original.getFromAccountId();
        Long holdId = systemAccounts.holdAccountId();
        Map<Long, Account> locked = locker.lock(List.of(walletId, holdId));

        // 4. Approve needs an active receiver (D13): freezing an account must stop money flowing IN to a suspect.
        //    Reject/expire is always allowed, even to a frozen sender: the money just goes back to its owner.
        if (approve && locked.get(walletId).getStatus() != AccountStatus.ACTIVE) {
            throw new ApiException("RECEIVER_NOT_ACTIVE", HttpStatus.UNPROCESSABLE_CONTENT,
                    "The receiver's wallet is not active; this hold can only be rejected");
        }

        // 5. Post the release or refund, then move the original forward. Same DB transaction: all or nothing.
        Instant now = clock.instant().truncatedTo(ChronoUnit.MICROS);
        BigDecimal amount = original.getAmount();
        LedgerTransaction movement = new LedgerTransaction("KSH-" + UUID.randomUUID(), null,
                approve ? TransactionType.HOLD_RELEASE : TransactionType.HOLD_REFUND, TransactionStatus.COMPLETED,
                amount, holdId, walletId, now);
        movement.relateTo(original.getId());
        ledger.post(movement, List.of(Leg.debit(holdId, amount), Leg.credit(walletId, amount)), locked);

        original.resolve(approve ? TransactionStatus.COMPLETED : TransactionStatus.REJECTED, now);
        FraudAssessment assessment = assessments.findByTransactionId(original.getId())
                .orElseThrow(() -> new IllegalStateException("Held transfer " + reference + " has no assessment"));
        assessment.recordReview(outcome, reviewerType, reviewerId, now);
        // No save() calls: both entities are managed, so dirty checking writes them at commit.

        return new HoldResolution(original.getReference(), original.getStatus(), outcome, movement.getReference(), now);
    }

    /** What the admin sees after resolving: the original's new status and the movement that settled it. */
    public record HoldResolution(String reference, TransactionStatus status, ReviewOutcome outcome,
                                 String settlementReference, Instant resolvedAt) {
    }
}
