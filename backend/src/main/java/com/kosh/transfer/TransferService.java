package com.kosh.transfer;

import com.kosh.account.Account;
import com.kosh.account.AccountLocker;
import com.kosh.account.AccountRepository;
import com.kosh.account.AccountStatus;
import com.kosh.account.SystemAccounts;
import com.kosh.category.Category;
import com.kosh.common.ApiException;
import com.kosh.common.BusinessDay;
import com.kosh.fraud.FraudAssessment;
import com.kosh.fraud.FraudAssessmentRepository;
import com.kosh.fraud.FraudContextBuilder;
import com.kosh.fraud.FraudDecision;
import com.kosh.fraud.FraudEngine;
import com.kosh.fraud.FraudEngine.FraudResult;
import com.kosh.ledger.LedgerService;
import com.kosh.ledger.LedgerTransaction;
import com.kosh.ledger.LedgerTransactionRepository;
import com.kosh.ledger.Leg;
import com.kosh.ledger.TransactionStatus;
import com.kosh.ledger.TransactionType;
import com.kosh.user.User;
import com.kosh.user.UserRepository;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.Clock;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

/**
 * ONE attempt at a transfer, in ONE database transaction (PLAN §6). Every business-rule failure throws, rolls back
 * and stores nothing (D8). A fraud BLOCK is different: it is NOT an exception. The attempt is stored (it feeds the
 * sender's fraud history) and the transaction commits; the controller turns it into 422 TRANSFER_BLOCKED.
 * TransferFacade wraps this with duplicate-key replay and one deadlock retry.
 */
@Service
public class TransferService {

    /** Past transfers that count toward today's limit (D9): money that left or is held, not blocked/rejected. */
    private static final List<TransactionStatus> COUNTS_FOR_DAILY_LIMIT =
            List.of(TransactionStatus.COMPLETED, TransactionStatus.PENDING_REVIEW);

    private final UserRepository users;
    private final AccountRepository accounts;
    private final AccountLocker locker;
    private final LedgerService ledger;
    private final LedgerTransactionRepository transactions;
    private final TransferLimits limits;
    private final SystemAccounts systemAccounts;
    private final FraudContextBuilder fraudContext;
    private final FraudEngine fraudEngine;
    private final FraudAssessmentRepository assessments;
    private final Clock clock;

    public TransferService(UserRepository users, AccountRepository accounts, AccountLocker locker, LedgerService ledger,
                           LedgerTransactionRepository transactions, TransferLimits limits, SystemAccounts systemAccounts,
                           FraudContextBuilder fraudContext, FraudEngine fraudEngine,
                           FraudAssessmentRepository assessments, Clock clock) {
        this.users = users;
        this.accounts = accounts;
        this.locker = locker;
        this.ledger = ledger;
        this.transactions = transactions;
        this.limits = limits;
        this.systemAccounts = systemAccounts;
        this.fraudContext = fraudContext;
        this.fraudEngine = fraudEngine;
        this.assessments = assessments;
        this.clock = clock;
    }

    @Transactional
    public TransferResponse execute(Long senderUserId, String idempotencyKey, TransferRequest request,
                                    Category category) {
        // --- Idempotency FIRST (D4, D5, D7): a retry must never run the checks or move money again.
        String fingerprint = RequestFingerprint.of(request);
        Optional<LedgerTransaction> earlier =
                transactions.findByInitiatorUserIdAndIdempotencyKey(senderUserId, idempotencyKey);
        if (earlier.isPresent()) {
            return replay(earlier.get(), fingerprint);
        }

        BigDecimal amount = request.amount().setScale(2, RoundingMode.UNNECESSARY);

        // --- Checks that need no lock: they depend only on the request and on data that doesn't move money.
        if (amount.compareTo(limits.maxPerTransfer()) > 0) {
            throw unprocessable("TRANSFER_LIMIT_EXCEEDED",
                    "A single transfer can be at most ₹" + limits.maxPerTransfer().toPlainString());
        }
        User recipient = users.findByEmail(request.recipientEmail())
                // Specific on purpose (D20): usability wins; email enumeration is an accepted, documented risk.
                .orElseThrow(() -> new ApiException("USER_NOT_FOUND", HttpStatus.NOT_FOUND, "No Kosh user with this email"));
        if (recipient.getId().equals(senderUserId)) {
            throw unprocessable("SELF_TRANSFER", "You cannot send money to yourself");
        }
        Long senderWalletId = accounts.findWalletIdByUserId(senderUserId)
                .orElseThrow(() -> new ApiException("USER_NOT_FOUND", HttpStatus.NOT_FOUND, "No wallet for this user"));
        // An admin has no wallet (D15). Same generic answer as a frozen wallet: don't reveal which (D20).
        Long recipientWalletId = accounts.findWalletIdByUserId(recipient.getId())
                .orElseThrow(TransferService::recipientUnavailable);

        // --- Lock both wallets in the global order (D1). Everything below sees the latest committed state
        //     (row locks + READ COMMITTED, D23), and a concurrent transfer touching either wallet waits.
        Map<Long, Account> locked = new HashMap<>(locker.lock(List.of(senderWalletId, recipientWalletId)));
        Account sender = locked.get(senderWalletId);
        Account receiver = locked.get(recipientWalletId);

        if (sender.getStatus() != AccountStatus.ACTIVE) {
            throw unprocessable("ACCOUNT_FROZEN", "Your wallet is frozen");
        }
        if (receiver.getStatus() != AccountStatus.ACTIVE) {
            throw recipientUnavailable();
        }
        if (sender.getBalance().compareTo(amount) < 0) {
            throw unprocessable("INSUFFICIENT_BALANCE", "Insufficient balance");
        }
        // MySQL DATETIME(6) keeps microseconds (and ROUNDS extra digits). Truncate now, so the createdAt we return
        // equals what a replay later reads back from the database.
        Instant now = clock.instant().truncatedTo(ChronoUnit.MICROS);
        Instant[] today = BusinessDay.window(now, clock.getZone());
        BigDecimal sentToday = transactions.sumOutgoing(
                senderWalletId, TransactionType.TRANSFER, COUNTS_FOR_DAILY_LIMIT, today[0], today[1]);
        if (sentToday.add(amount).compareTo(limits.maxPerDay()) > 0) {
            throw unprocessable("DAILY_LIMIT_EXCEEDED", "Daily transfer limit is ₹" + limits.maxPerDay().toPlainString()
                    + "; ₹" + sentToday.toPlainString() + " already sent today");
        }

        // --- Fraud (PLAN §6 steps 5–6): history is read AFTER the lock, so a burst of parallel transfers from one
        //     sender is evaluated one by one, each seeing the ones before it.
        FraudResult verdict = fraudEngine.evaluate(
                fraudContext.build(sender, recipientWalletId, amount, now.atZone(clock.getZone())));

        // --- Record and post according to the decision (PLAN §5). to_account_id is always the intended
        //     recipient, even for a hold: approval (step 3) needs to know where the money goes.
        LedgerTransaction tx = new LedgerTransaction("KSH-" + UUID.randomUUID(), senderUserId, TransactionType.TRANSFER,
                statusFor(verdict.decision()), amount, senderWalletId, recipientWalletId, now);
        tx.describe(request.note(), category); // decided by TransferFacade, before the transaction
        tx.recordRequest(idempotencyKey, fingerprint);
        switch (verdict.decision()) {
            case ALLOW -> ledger.post(tx,
                    List.of(Leg.debit(senderWalletId, amount), Leg.credit(recipientWalletId, amount)), locked);
            case REVIEW -> {
                // SYSTEM_HOLD is locked only now, and only for holds. It is LAST in the global order (D1), so taking
                // it after the wallets keeps the order; and ALLOW transfers never contend on this shared row.
                Long holdId = systemAccounts.holdAccountId();
                locked.putAll(locker.lock(List.of(holdId)));
                ledger.post(tx, List.of(Leg.debit(senderWalletId, amount), Leg.credit(holdId, amount)), locked);
            }
            case BLOCK -> transactions.save(tx); // stored (D8), no entries: no money moves
        }
        assessments.save(new FraudAssessment(tx.getId(), verdict.score(), verdict.decision(),
                verdict.triggeredRules(), now));

        return response(tx, tx.getStatus(), recipient.getEmail());
    }

    private static TransactionStatus statusFor(FraudDecision decision) {
        return switch (decision) {
            case ALLOW -> TransactionStatus.COMPLETED;
            case REVIEW -> TransactionStatus.PENDING_REVIEW;
            case BLOCK -> TransactionStatus.BLOCKED;
        };
    }

    private static TransferResponse response(LedgerTransaction tx, TransactionStatus status, String recipientEmail) {
        return new TransferResponse(tx.getReference(), status, tx.getAmount(), recipientEmail, tx.getNote(),
                tx.getCreatedAt());
    }

    /** Used by TransferFacade after a duplicate-key race: a NEW, read-only transaction (the failed one is gone). */
    @Transactional(readOnly = true)
    public Optional<TransferResponse> replayExisting(Long senderUserId, String idempotencyKey, TransferRequest request) {
        return transactions.findByInitiatorUserIdAndIdempotencyKey(senderUserId, idempotencyKey)
                .map(original -> replay(original, RequestFingerprint.of(request)));
    }

    /**
     * Same key seen before. Same request → return the ORIGINAL result (same reference, same status), so the
     * client can retry blindly. Different request → refuse: a key means "this exact request" (D5).
     * Note: only stored transactions can be replayed. Failed attempts are not stored (D8), so retrying a
     * failed request re-runs it, which is what we want after, say, a top-up fixed the balance.
     */
    TransferResponse replay(LedgerTransaction original, String fingerprint) {
        if (!original.getRequestFingerprint().equals(fingerprint)) {
            throw unprocessable("IDEMPOTENCY_KEY_REUSED",
                    "This Idempotency-Key was already used for a different transfer");
        }
        Long recipientUserId = accounts.findById(original.getToAccountId()).orElseThrow().getUserId();
        String recipientEmail = users.findById(recipientUserId).orElseThrow().getEmail();
        return response(original, originalStatus(original), recipientEmail);
    }

    /**
     * D7: a replay returns the ORIGINAL outcome. A hold that an admin has since approved is still answered as
     * PENDING_REVIEW / 202, because that is what this request originally got; the current state is what
     * GET /api/transactions/{reference} (milestone 6) is for. The fraud decision never changes, so it is the record
     * of the original outcome. (No assessment = a transfer made before milestone 5: its status never changed.)
     */
    private TransactionStatus originalStatus(LedgerTransaction original) {
        return assessments.findByTransactionId(original.getId())
                .map(a -> statusFor(a.getDecision()))
                .orElse(original.getStatus());
    }

    private static ApiException recipientUnavailable() {
        return unprocessable("RECIPIENT_UNAVAILABLE", "This recipient can't receive money right now");
    }

    private static ApiException unprocessable(String code, String message) {
        return new ApiException(code, HttpStatus.UNPROCESSABLE_CONTENT, message);
    }
}
