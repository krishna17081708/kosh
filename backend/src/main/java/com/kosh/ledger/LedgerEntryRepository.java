package com.kosh.ledger;

import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.math.BigDecimal;
import java.util.List;

/** Insert and read only. There is deliberately no code that updates or deletes ledger entries. */
public interface LedgerEntryRepository extends JpaRepository<LedgerEntry, Long> {

    List<LedgerEntry> findByTransactionId(Long transactionId);

    /** Invariant 1 (PLAN §4): all ledger entries ever written sum to zero. Money is never created or destroyed. */
    @Query("select coalesce(sum(e.amount), 0) from LedgerEntry e")
    BigDecimal sumAll();

    /** Invariant 2 (PLAN §4): an account's balance must equal this sum. Used by tests now, ledger health later. */
    @Query("select coalesce(sum(e.amount), 0) from LedgerEntry e where e.accountId = :accountId")
    BigDecimal sumByAccount(@Param("accountId") Long accountId);

    /** Invariant 1, per transaction: ids of transactions whose own legs don't sum to zero (should be none). */
    @Query("select e.transactionId from LedgerEntry e group by e.transactionId having sum(e.amount) <> 0")
    List<Long> unbalancedTransactionIds(Pageable limit);

    /**
     * Invariant 2: ids of accounts whose cached balance differs from the sum of their entries (should be none).
     * One query over all accounts, not one per account. Cost: reads every ledger entry; fine at this scale, and the
     * reason a real bank would check incrementally (per day, per account) instead.
     */
    @Query("""
            select a.id from Account a
            where a.balance <> (select coalesce(sum(e.amount), 0) from LedgerEntry e where e.accountId = a.id)""")
    List<Long> accountsWhoseBalanceDiffersFromEntries(Pageable limit);
}
