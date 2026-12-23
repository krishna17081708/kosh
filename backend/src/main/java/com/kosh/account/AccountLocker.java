package com.kosh.account;

import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

import java.util.ArrayList;
import java.util.Collection;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.TreeSet;

/**
 * The single place that locks accounts, always in the GLOBAL ORDER (PLAN D1):
 * user wallets by ascending id, then SYSTEM_FUNDING, then SYSTEM_HOLD.
 *
 * Deadlock: T1 locks A then waits for B, while T2 locks B then waits for A; both wait forever.
 * If every transaction locks in the same order, the cycle cannot form.
 *
 * Rule for callers: lock BEFORE reading the accounts in this transaction. If an Account is already in the
 * persistence context, Hibernate may return that cached copy instead of the freshly locked row's values.
 */
@Component
public class AccountLocker {

    private final AccountRepository accounts;
    private final SystemAccounts systemAccounts;

    public AccountLocker(AccountRepository accounts, SystemAccounts systemAccounts) {
        this.accounts = accounts;
        this.systemAccounts = systemAccounts;
    }

    /**
     * MANDATORY: throws if there is no transaction. Without one, each SELECT ... FOR UPDATE would run in
     * auto-commit mode, and the lock would be released the moment the statement finished: a silent no-op.
     */
    @Transactional(propagation = Propagation.MANDATORY)
    public Map<Long, Account> lock(Collection<Long> accountIds) {
        Map<Long, Account> locked = new LinkedHashMap<>();
        for (Long id : lockOrder(accountIds, systemAccounts.fundingAccountId(), systemAccounts.holdAccountId())) {
            // One statement per row, in our order. (One "WHERE id IN (...)" would let InnoDB pick the order:
            // by id, which puts the system accounts, ids 1 and 2, FIRST, breaking D1.)
            Account account = accounts.findByIdForUpdate(id)
                    .orElseThrow(() -> new IllegalStateException("Account " + id + " does not exist"));
            locked.put(id, account);
        }
        return locked;
    }

    /** Pure function, so the ordering rule can be unit-tested without a database. */
    static List<Long> lockOrder(Collection<Long> ids, Long fundingId, Long holdId) {
        TreeSet<Long> wallets = new TreeSet<>(ids);   // sorted ascending, duplicates removed
        boolean funding = wallets.remove(fundingId);
        boolean hold = wallets.remove(holdId);
        List<Long> order = new ArrayList<>(wallets);
        if (funding) order.add(fundingId);
        if (hold) order.add(holdId);
        return order;
    }
}
