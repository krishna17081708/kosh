package com.kosh.ledger;

import jakarta.persistence.LockModeType;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.Collection;
import java.util.List;
import java.util.Optional;

public interface LedgerTransactionRepository extends JpaRepository<LedgerTransaction, Long> {

    Optional<LedgerTransaction> findByReference(String reference);

    /** Admin view of every transaction, optionally one status. Newest first by id (= insert order, primary key). */
    @Query("select t from LedgerTransaction t where (:status is null or t.status = :status) order by t.id desc")
    Page<LedgerTransaction> findAllForAdmin(@Param("status") TransactionStatus status, Pageable pageable);

    /** The fraud review queue: held transfers, oldest first, because the oldest is closest to expiry (D12). */
    Page<LedgerTransaction> findByTypeAndStatusOrderByCreatedAtAscIdAsc(TransactionType type, TransactionStatus status,
                                                                         Pageable pageable);

    /**
     * SELECT ... FOR UPDATE on the transaction row (D3). Two admins (or an admin and the expiry job) resolving the
     * same hold queue here; the second sees the first's committed status and gets 409. A locking read always reads
     * the latest committed row, whatever the isolation level.
     */
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select t from LedgerTransaction t where t.reference = :reference")
    Optional<LedgerTransaction> findByReferenceForUpdate(@Param("reference") String reference);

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

    /**
     * Holds due for expiry (D12), oldest first. Uses INDEX (status, created_at): an equality on status, then a range
     * on created_at, so MySQL reads only the due rows. Returns references only: each hold is then resolved in its
     * own transaction, which locks and re-checks the row (it may have been approved meanwhile).
     */
    @Query("""
            select t.reference from LedgerTransaction t
            where t.status = com.kosh.ledger.TransactionStatus.PENDING_REVIEW
              and t.type = com.kosh.ledger.TransactionType.TRANSFER and t.createdAt < :cutoff
            order by t.createdAt""")
    List<String> findHoldReferencesCreatedBefore(@Param("cutoff") Instant cutoff, Pageable batch);

    /** Invariant 3: total amount of transfers waiting in SYSTEM_HOLD. */
    @Query("""
            select coalesce(sum(t.amount), 0) from LedgerTransaction t
            where t.status = com.kosh.ledger.TransactionStatus.PENDING_REVIEW
              and t.type = com.kosh.ledger.TransactionType.TRANSFER""")
    BigDecimal sumPendingHolds();

    /** Invariant 4: holds still pending although created before the cutoff. */
    @Query("""
            select count(t) from LedgerTransaction t
            where t.status = com.kosh.ledger.TransactionStatus.PENDING_REVIEW
              and t.type = com.kosh.ledger.TransactionType.TRANSFER and t.createdAt < :cutoff""")
    long countHoldsCreatedBefore(@Param("cutoff") Instant cutoff);

    // --- A user's own history (PLAN §9, D14). One rule, used by the list, the single lookup and the dashboard:
    //     outgoing TOPUP/TRANSFER rows in any status, incoming ones only once COMPLETED. So a receiver never sees a
    //     held, blocked or rejected transfer, and HOLD_RELEASE / HOLD_REFUND (internal settlement rows, from or to
    //     SYSTEM_HOLD) never appear: the user sees the transfer itself, with its final status.
    String VISIBLE_TO_WALLET = """
            t.type in (com.kosh.ledger.TransactionType.TOPUP, com.kosh.ledger.TransactionType.TRANSFER)
            and (t.fromAccountId = :walletId
                 or (t.toAccountId = :walletId and t.status = com.kosh.ledger.TransactionStatus.COMPLETED))""";

    @Query("select t from LedgerTransaction t where " + VISIBLE_TO_WALLET
            + " and (:type is null or t.type = :type) order by t.createdAt desc, t.id desc")
    Page<LedgerTransaction> findVisibleToWallet(@Param("walletId") Long walletId, @Param("type") TransactionType type,
                                                Pageable page);

    @Query("select t from LedgerTransaction t where t.reference = :reference and " + VISIBLE_TO_WALLET)
    Optional<LedgerTransaction> findVisibleByReference(@Param("walletId") Long walletId,
                                                       @Param("reference") String reference);

    @Query("select t from LedgerTransaction t where " + VISIBLE_TO_WALLET + " and t.createdAt >= :from")
    List<LedgerTransaction> findVisibleSince(@Param("walletId") Long walletId, @Param("from") Instant from);

    // --- Fraud history (PLAN §7, counting table D9). All filter on from_account_id first, so they use the index
    //     (from_account_id, created_at): cost grows with ONE sender's history, not with the whole table.

    @Query("""
            select count(t) from LedgerTransaction t
            where t.fromAccountId = :accountId and t.type = :type and t.status in :statuses and t.createdAt >= :from""")
    long countOutgoingSince(@Param("accountId") Long accountId, @Param("type") TransactionType type,
                            @Param("statuses") Collection<TransactionStatus> statuses, @Param("from") Instant from);

    @Query("""
            select coalesce(sum(t.amount), 0) from LedgerTransaction t
            where t.fromAccountId = :accountId and t.type = :type and t.status in :statuses and t.createdAt >= :from""")
    BigDecimal sumOutgoingSince(@Param("accountId") Long accountId, @Param("type") TransactionType type,
                                @Param("statuses") Collection<TransactionStatus> statuses, @Param("from") Instant from);

    @Query("""
            select distinct t.toAccountId from LedgerTransaction t
            where t.fromAccountId = :accountId and t.type = :type and t.createdAt >= :from""")
    List<Long> distinctRecipientsSince(@Param("accountId") Long accountId, @Param("type") TransactionType type,
                                       @Param("from") Instant from);

    boolean existsByFromAccountIdAndToAccountIdAndTypeAndStatus(Long fromAccountId, Long toAccountId,
                                                                TransactionType type, TransactionStatus status);
}
