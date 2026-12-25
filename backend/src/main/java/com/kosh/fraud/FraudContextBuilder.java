package com.kosh.fraud;

import com.kosh.account.Account;
import com.kosh.ledger.LedgerTransactionRepository;
import com.kosh.ledger.TransactionStatus;
import com.kosh.ledger.TransactionType;
import org.springframework.stereotype.Component;

import java.math.BigDecimal;
import java.time.Duration;
import java.time.Instant;
import java.time.ZonedDateTime;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

/**
 * Reads the sender's history and fills a FraudContext. Encodes the counting table (PLAN §7, D9):
 *
 *   status of a past transfer   | velocity / fan-out | average (LARGE_AMOUNT) | "known recipient"
 *   COMPLETED                   |        yes         |          yes           |       yes
 *   PENDING_REVIEW              |        yes         |          no            |       no
 *   BLOCKED, REJECTED           |        yes         |          no            |       no
 *
 * Every ATTEMPT counts toward velocity (a fraudster's blocked tries are exactly the signal), but only money that
 * really moved counts toward the average, so large blocked attempts can't raise it.
 *
 * MUST be called after the sender's wallet is locked (TransferService does): parallel transfers from one sender
 * then run one at a time, and each sees the ones before it (READ COMMITTED, D23).
 */
@Component
public class FraudContextBuilder {

    private static final List<TransactionStatus> EVERY_ATTEMPT = List.of(TransactionStatus.values());
    private static final List<TransactionStatus> MONEY_MOVED = List.of(TransactionStatus.COMPLETED);

    private final LedgerTransactionRepository transactions;

    public FraudContextBuilder(LedgerTransactionRepository transactions) {
        this.transactions = transactions;
    }

    public FraudContext build(Account sender, Long recipientWalletId, BigDecimal amount, ZonedDateTime now) {
        Long walletId = sender.getId();
        Instant instant = now.toInstant();

        long completedCount = transactions.countOutgoingSince(walletId, TransactionType.TRANSFER, MONEY_MOVED, Instant.EPOCH);
        BigDecimal completedTotal = transactions.sumOutgoingSince(walletId, TransactionType.TRANSFER, MONEY_MOVED, Instant.EPOCH);
        long attempts = transactions.countOutgoingSince(walletId, TransactionType.TRANSFER, EVERY_ATTEMPT,
                instant.minus(Duration.ofMinutes(10)));

        Set<Long> recipients = new HashSet<>(transactions.distinctRecipientsSince(walletId, TransactionType.TRANSFER,
                instant.minus(Duration.ofHours(1))));
        recipients.add(recipientWalletId); // "including this one" (PLAN §7); a Set, so a repeat recipient isn't double-counted

        boolean known = transactions.existsByFromAccountIdAndToAccountIdAndTypeAndStatus(
                walletId, recipientWalletId, TransactionType.TRANSFER, TransactionStatus.COMPLETED);

        return new FraudContext(amount, now, sender.getBalance(), sender.getCreatedAt().atZone(now.getZone()),
                completedCount, completedTotal, attempts, recipients.size(), known);
    }
}
