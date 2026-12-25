package com.kosh.ledger;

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
}
