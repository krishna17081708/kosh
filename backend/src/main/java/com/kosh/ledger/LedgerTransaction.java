package com.kosh.ledger;

import com.kosh.category.Category;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

import java.math.BigDecimal;
import java.time.Instant;

/**
 * One business operation (top-up, transfer, hold release/refund). Its money movements are LedgerEntry rows.
 * Named LedgerTransaction to avoid confusion with database transactions and @Transactional.
 */
@Entity
@Table(name = "transactions")
public class LedgerTransaction {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(nullable = false, length = 40, updatable = false)
    private String reference;

    @Column(name = "initiator_user_id", updatable = false)
    private Long initiatorUserId;

    @Column(name = "idempotency_key", length = 64, updatable = false)
    private String idempotencyKey;

    @Column(name = "request_fingerprint", length = 64, updatable = false)
    private String requestFingerprint;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 20, updatable = false)
    private TransactionType type;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 20)
    private TransactionStatus status;

    @Column(nullable = false, precision = 19, scale = 2, updatable = false)
    private BigDecimal amount;

    @Column(name = "from_account_id", nullable = false, updatable = false)
    private Long fromAccountId;

    @Column(name = "to_account_id", nullable = false, updatable = false)
    private Long toAccountId;

    @Column(length = 140, updatable = false)
    private String note;

    @Enumerated(EnumType.STRING)
    @Column(length = 20, updatable = false)
    private Category category;

    @Column(name = "related_transaction_id", updatable = false)
    private Long relatedTransactionId;

    @Column(name = "created_at", nullable = false, updatable = false)
    private Instant createdAt;

    @Column(name = "resolved_at")
    private Instant resolvedAt;

    protected LedgerTransaction() {
    }

    public LedgerTransaction(String reference, Long initiatorUserId, TransactionType type, TransactionStatus status,
                             BigDecimal amount, Long fromAccountId, Long toAccountId, Instant createdAt) {
        this.reference = reference;
        this.initiatorUserId = initiatorUserId;
        this.type = type;
        this.status = status;
        this.amount = amount;
        this.fromAccountId = fromAccountId;
        this.toAccountId = toAccountId;
        this.createdAt = createdAt;
    }

    /** Idempotency data from the client request (D4, D5). Set once, before the first save. */
    public void recordRequest(String idempotencyKey, String requestFingerprint) {
        this.idempotencyKey = idempotencyKey;
        this.requestFingerprint = requestFingerprint;
    }

    public void describe(String note, Category category) {
        this.note = note;
        this.category = category;
    }

    public void relateTo(Long relatedTransactionId) {
        this.relatedTransactionId = relatedTransactionId;
    }

    /**
     * The only status change allowed after creation (D3): a held transfer is resolved once,
     * PENDING_REVIEW → COMPLETED or REJECTED. Anything else is a bug, so it throws.
     */
    public void resolve(TransactionStatus outcome, Instant at) {
        if (status != TransactionStatus.PENDING_REVIEW) {
            throw new IllegalStateException("Transaction " + reference + " is already " + status);
        }
        if (outcome != TransactionStatus.COMPLETED && outcome != TransactionStatus.REJECTED) {
            throw new IllegalArgumentException("A hold can only become COMPLETED or REJECTED, not " + outcome);
        }
        this.status = outcome;
        this.resolvedAt = at;
    }

    public Long getId() { return id; }
    public String getReference() { return reference; }
    public Long getInitiatorUserId() { return initiatorUserId; }
    public String getIdempotencyKey() { return idempotencyKey; }
    public String getRequestFingerprint() { return requestFingerprint; }
    public TransactionType getType() { return type; }
    public TransactionStatus getStatus() { return status; }
    public BigDecimal getAmount() { return amount; }
    public Long getFromAccountId() { return fromAccountId; }
    public Long getToAccountId() { return toAccountId; }
    public String getNote() { return note; }
    public Category getCategory() { return category; }
    public Long getRelatedTransactionId() { return relatedTransactionId; }
    public Instant getCreatedAt() { return createdAt; }
    public Instant getResolvedAt() { return resolvedAt; }
}
