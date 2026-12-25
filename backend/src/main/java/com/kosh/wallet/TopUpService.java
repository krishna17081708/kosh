package com.kosh.wallet;

import com.kosh.account.Account;
import com.kosh.account.AccountLocker;
import com.kosh.account.AccountRepository;
import com.kosh.account.AccountStatus;
import com.kosh.account.SystemAccounts;
import com.kosh.common.ApiException;
import com.kosh.common.BusinessDay;
import com.kosh.ledger.LedgerEntryRepository;
import com.kosh.ledger.LedgerService;
import com.kosh.ledger.LedgerTransaction;
import com.kosh.ledger.LedgerTransactionRepository;
import com.kosh.ledger.Leg;
import com.kosh.ledger.TransactionStatus;
import com.kosh.ledger.TransactionType;
import com.kosh.transfer.RequestFingerprint;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.Clock;
import java.time.Instant;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

/** Simulated "add money": SYSTEM_FUNDING → user wallet (PLAN §5). No fraud rules (D17). */
@Service
public class TopUpService {

    private final AccountRepository accounts;
    private final AccountLocker locker;
    private final SystemAccounts systemAccounts;
    private final LedgerService ledger;
    private final LedgerTransactionRepository transactions;
    private final LedgerEntryRepository entries;
    private final TopUpLimits limits;
    private final Clock clock;

    public TopUpService(AccountRepository accounts, AccountLocker locker, SystemAccounts systemAccounts,
                        LedgerService ledger, LedgerTransactionRepository transactions, LedgerEntryRepository entries,
                        TopUpLimits limits, Clock clock) {
        this.accounts = accounts;
        this.locker = locker;
        this.systemAccounts = systemAccounts;
        this.ledger = ledger;
        this.transactions = transactions;
        this.entries = entries;
        this.limits = limits;
        this.clock = clock;
    }

    @Transactional
    public TopUpResponse topUp(Long userId, String idempotencyKey, BigDecimal requested) {
        BigDecimal amount = requested.setScale(2, RoundingMode.UNNECESSARY); // already ≤ 2 decimals (validated)
        String fingerprint = RequestFingerprint.ofTopUp(amount);

        // 1. Find the wallet id (id only, no entity), then LOCK THE WALLET before reading anything else.
        Long walletId = accounts.findWalletIdByUserId(userId)
                .orElseThrow(() -> new ApiException("USER_NOT_FOUND", HttpStatus.NOT_FOUND, "No wallet for this user"));
        Map<Long, Account> locked = new HashMap<>(locker.lock(List.of(walletId)));

        // 2. Idempotency AFTER the wallet lock (unlike transfers): two requests with the same key queue on this
        //    row, and READ COMMITTED (D23) lets the second one's lookup see the first one's committed row. So the
        //    same-key race ends in a replay here, with no duplicate-key error and no facade. UNIQUE (user, key)
        //    stays as the backstop. Cost: a replay now waits for the wallet lock.
        Optional<LedgerTransaction> earlier = transactions.findByInitiatorUserIdAndIdempotencyKey(userId, idempotencyKey);
        if (earlier.isPresent()) {
            return replay(earlier.get(), fingerprint, walletId);
        }

        // Checked after the lookup, so a stored top-up still replays even if the limit is lowered later.
        if (amount.compareTo(limits.maxPerTopUp()) > 0) {
            throw limitExceeded("A single top-up can be at most ₹" + limits.maxPerTopUp().toPlainString());
        }

        // 3. Lock SYSTEM_FUNDING only for a real top-up. Wallet first, FUNDING second: still the global order (D1).
        //    A replay never touches this hot, shared row.
        Long fundingId = systemAccounts.fundingAccountId();
        locked.putAll(locker.lock(List.of(fundingId)));
        Account wallet = locked.get(walletId);

        // 4. Checks run AFTER the lock: two concurrent top-ups are serialised, so the second sees the first
        //    in today's total. Checked before the lock, both could pass with ₹99,000 already used.
        if (wallet.getStatus() != AccountStatus.ACTIVE) {
            throw new ApiException("ACCOUNT_FROZEN", HttpStatus.UNPROCESSABLE_CONTENT, "This wallet is frozen");
        }
        Instant now = clock.instant();
        Instant[] today = BusinessDay.window(now, clock.getZone());
        BigDecimal usedToday = transactions.sumIncoming(
                walletId, TransactionType.TOPUP, TransactionStatus.COMPLETED, today[0], today[1]);
        if (usedToday.add(amount).compareTo(limits.maxPerDay()) > 0) {
            throw limitExceeded("Daily top-up limit is ₹" + limits.maxPerDay().toPlainString()
                    + "; ₹" + usedToday.toPlainString() + " already added today");
        }

        // 5. Post: FUNDING −amount, wallet +amount. Same transaction as the checks above.
        LedgerTransaction tx = new LedgerTransaction("KSH-" + UUID.randomUUID(), userId, TransactionType.TOPUP,
                TransactionStatus.COMPLETED, amount, fundingId, walletId, now);
        tx.recordRequest(idempotencyKey, fingerprint);
        ledger.post(tx, List.of(Leg.debit(fundingId, amount), Leg.credit(walletId, amount)), locked);

        return new TopUpResponse(tx.getReference(), amount, wallet.getBalance(), tx.getStatus());
    }

    /**
     * Same key seen before. Same request → the ORIGINAL response (D7), including the balance as it was right after
     * that top-up (the wallet entry's balance_after), not today's balance: a replay must be byte-for-byte stable.
     * Different request (other amount, or a key first used for a transfer) → 422 (D5).
     */
    private TopUpResponse replay(LedgerTransaction original, String fingerprint, Long walletId) {
        if (!original.getRequestFingerprint().equals(fingerprint)) {
            throw new ApiException("IDEMPOTENCY_KEY_REUSED", HttpStatus.UNPROCESSABLE_CONTENT,
                    "This Idempotency-Key was already used for a different request");
        }
        BigDecimal balanceAfter = entries.findByTransactionId(original.getId()).stream()
                .filter(e -> e.getAccountId().equals(walletId))
                .findFirst().orElseThrow().getBalanceAfter();
        return new TopUpResponse(original.getReference(), original.getAmount(), balanceAfter, original.getStatus());
    }


    private static ApiException limitExceeded(String message) {
        return new ApiException("TOPUP_LIMIT_EXCEEDED", HttpStatus.UNPROCESSABLE_CONTENT, message);
    }
}
