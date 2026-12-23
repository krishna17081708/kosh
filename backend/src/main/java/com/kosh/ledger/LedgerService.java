package com.kosh.ledger;

import com.kosh.account.Account;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;

/**
 * The only code that writes ledger entries and changes balances (PLAN §5).
 * Invariant enforced here: a transaction's legs sum to exactly zero, so money is only ever MOVED,
 * never created or destroyed.
 */
@Service
public class LedgerService {

    private final LedgerTransactionRepository transactions;
    private final LedgerEntryRepository entries;

    public LedgerService(LedgerTransactionRepository transactions, LedgerEntryRepository entries) {
        this.transactions = transactions;
        this.entries = entries;
    }

    /**
     * Saves the transaction, then for each leg: changes the balance and appends an entry with balance_after.
     *
     * @param locked the accounts returned by AccountLocker.lock(...) in THIS transaction. Every leg's account
     *               must be in it: the map is the caller's proof that the rows are locked.
     *
     * MANDATORY: posting must be part of the caller's transaction, so the caller's checks (balance, limits)
     * and these writes commit or roll back together. Any exception rolls back everything, including balances.
     */
    @Transactional(propagation = Propagation.MANDATORY)
    public List<LedgerEntry> post(LedgerTransaction transaction, List<Leg> legs, Map<Long, Account> locked) {
        // 1. Validate everything BEFORE writing anything.
        if (legs.size() < 2) {
            throw new IllegalArgumentException("A posting needs at least two legs");
        }
        BigDecimal sum = legs.stream().map(Leg::amount).reduce(BigDecimal.ZERO, BigDecimal::add);
        if (sum.signum() != 0) {
            throw new IllegalArgumentException("Legs must sum to zero, but sum to " + sum);
        }
        for (Leg leg : legs) {
            if (!locked.containsKey(leg.accountId())) {
                throw new IllegalStateException("Account " + leg.accountId() + " was not locked before posting");
            }
        }

        // 2. Write. The transaction row first: entries reference its id (foreign key).
        transactions.save(transaction);
        List<LedgerEntry> written = new ArrayList<>();
        for (Leg leg : legs) {
            // apply() enforces "wallet >= 0"; it throws for an overdraft and the whole posting rolls back.
            BigDecimal balanceAfter = locked.get(leg.accountId()).apply(leg.amount());
            written.add(entries.save(new LedgerEntry(
                    transaction.getId(), leg.accountId(), leg.amount(), balanceAfter, transaction.getCreatedAt())));
        }
        // No accounts.save(...): the Account objects are managed, so Hibernate's dirty checking
        // writes the new balances at flush/commit.
        return written;
    }
}
