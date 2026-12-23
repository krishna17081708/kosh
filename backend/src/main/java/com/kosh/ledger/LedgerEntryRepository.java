package com.kosh.ledger;

import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;

/** Insert and read only. There is deliberately no code that updates or deletes ledger entries. */
public interface LedgerEntryRepository extends JpaRepository<LedgerEntry, Long> {

    List<LedgerEntry> findByTransactionId(Long transactionId);
}
