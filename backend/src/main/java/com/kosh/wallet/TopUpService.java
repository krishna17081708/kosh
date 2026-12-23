package com.kosh.wallet;

import com.kosh.account.Account;
import com.kosh.account.AccountLocker;
import com.kosh.account.AccountRepository;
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
import java.math.RoundingMode;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/** Simulated "add money": SYSTEM_FUNDING → user wallet (PLAN §5). No fraud rules (D17). */
@Service
public class TopUpService {

    private final AccountRepository accounts;
    private final AccountLocker locker;
    private final SystemAccounts systemAccounts;
    private final LedgerService ledger;
    private final LedgerTransactionRepository transactions;
    private final TopUpLimits limits;
    private final Clock clock;

    public TopUpService(AccountRepository accounts, AccountLocker locker, SystemAccounts systemAccounts,
                        LedgerService ledger, LedgerTransactionRepository transactions, TopUpLimits limits, Clock clock) {
        this.accounts = accounts;
        this.locker = locker;
        this.systemAccounts = systemAccounts;
        this.ledger = ledger;
        this.transactions = transactions;
        this.limits = limits;
        this.clock = clock;
    }

    @Transactional
    public TopUpResponse topUp(Long userId, BigDecimal requested) {
        BigDecimal amount = requested.setScale(2, RoundingMode.UNNECESSARY); // already ≤ 2 decimals (validated)
        if (amount.compareTo(limits.maxPerTopUp()) > 0) {
            throw limitExceeded("A single top-up can be at most ₹" + limits.maxPerTopUp().toPlainString());
        }

        // 1. Find the wallet id (id only, no entity), then LOCK before reading anything else.
        Long walletId = accounts.findWalletIdByUserId(userId)
                .orElseThrow(() -> new ApiException("USER_NOT_FOUND", HttpStatus.NOT_FOUND, "No wallet for this user"));
        Long fundingId = systemAccounts.fundingAccountId();
        Map<Long, Account> locked = locker.lock(List.of(walletId, fundingId));
        Account wallet = locked.get(walletId);

        // 2. Checks run AFTER the lock: two concurrent top-ups are serialised, so the second sees the first
        //    in today's total. Checked before the lock, both could pass with ₹99,000 already used.
        if (wallet.getStatus() != AccountStatus.ACTIVE) {
            throw new ApiException("ACCOUNT_FROZEN", HttpStatus.UNPROCESSABLE_CONTENT, "This wallet is frozen");
        }
        Instant now = clock.instant();
        Instant[] today = dayWindow(now, clock.getZone());
        BigDecimal usedToday = transactions.sumIncoming(
                walletId, TransactionType.TOPUP, TransactionStatus.COMPLETED, today[0], today[1]);
        if (usedToday.add(amount).compareTo(limits.maxPerDay()) > 0) {
            throw limitExceeded("Daily top-up limit is ₹" + limits.maxPerDay().toPlainString()
                    + "; ₹" + usedToday.toPlainString() + " already added today");
        }

        // 3. Post: FUNDING −amount, wallet +amount. Same transaction as the checks above.
        LedgerTransaction tx = new LedgerTransaction("KSH-" + UUID.randomUUID(), userId, TransactionType.TOPUP,
                TransactionStatus.COMPLETED, amount, fundingId, walletId, now);
        ledger.post(tx, List.of(Leg.debit(fundingId, amount), Leg.credit(walletId, amount)), locked);

        return new TopUpResponse(tx.getReference(), amount, wallet.getBalance(), tx.getStatus());
    }

    /**
     * [start of today, start of tomorrow) in the business zone (D10, D11), as UTC instants for the query.
     * At 00:30 in Kolkata it is still "yesterday" in UTC: using the server's UTC date would be wrong.
     */
    static Instant[] dayWindow(Instant now, ZoneId zone) {
        LocalDate day = now.atZone(zone).toLocalDate();
        return new Instant[] {day.atStartOfDay(zone).toInstant(), day.plusDays(1).atStartOfDay(zone).toInstant()};
    }

    private static ApiException limitExceeded(String message) {
        return new ApiException("TOPUP_LIMIT_EXCEEDED", HttpStatus.UNPROCESSABLE_CONTENT, message);
    }
}
