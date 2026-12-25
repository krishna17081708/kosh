package com.kosh.ledger;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.Collection;
import java.util.Optional;

public interface LedgerTransactionRepository extends JpaRepository<LedgerTransaction, Long> {

    Optional<LedgerTransaction> findByReference(String reference);

    /** Idempotency lookup (D4). Backed by UNIQUE (initiator_user_id, idempotency_key). */
    Optional<LedgerTransaction> findByInitiatorUserIdAndIdempotencyKey(Long initiatorUserId, String idempotencyKey);

    /**
     * Total of one type of transaction INTO an account in [from, to). Uses index (to_account_id, created_at).
     * coalesce: SUM over zero rows is NULL in SQL, and we want 0.
     */
    @Query("""
            select coalesce(sum(t.amount), 0) from LedgerTransaction t
            where t.toAccountId = :accountId and t.type = :type and t.status = :status
              and t.createdAt >= :from and t.createdAt < :to""")
    BigDecimal sumIncoming(@Param("accountId") Long accountId, @Param("type") TransactionType type,
                           @Param("status") TransactionStatus status,
                           @Param("from") Instant from, @Param("to") Instant to);

    /**
     * Total of one type of transaction OUT of an account in [from, to), for the given statuses.
     * The daily transfer limit counts COMPLETED + PENDING_REVIEW, not BLOCKED/REJECTED (PLAN D9).
     * Uses index (from_account_id, created_at).
     */
    @Query("""
            select coalesce(sum(t.amount), 0) from LedgerTransaction t
            where t.fromAccountId = :accountId and t.type = :type and t.status in :statuses
              and t.createdAt >= :from and t.createdAt < :to""")
    BigDecimal sumOutgoing(@Param("accountId") Long accountId, @Param("type") TransactionType type,
                           @Param("statuses") Collection<TransactionStatus> statuses,
                           @Param("from") Instant from, @Param("to") Instant to);
}
