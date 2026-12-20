package com.kosh.fraud;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.type.SqlTypes;

import java.time.Instant;
import java.util.List;

/** The fraud engine's verdict on one transfer, plus the human/system review of a held transfer. */
@Entity
@Table(name = "fraud_assessments")
public class FraudAssessment {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "transaction_id", nullable = false, updatable = false)
    private Long transactionId;

    @Column(nullable = false, updatable = false)
    private int score;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 10, updatable = false)
    private FraudDecision decision;

    /** Stored in a MySQL JSON column; Hibernate converts the list to/from JSON. */
    @JdbcTypeCode(SqlTypes.JSON)
    @Column(name = "triggered_rules", nullable = false, updatable = false)
    private List<TriggeredRule> triggeredRules;

    @Enumerated(EnumType.STRING)
    @Column(name = "review_outcome", length = 10)
    private ReviewOutcome reviewOutcome;

    @Enumerated(EnumType.STRING)
    @Column(name = "reviewed_by_type", length = 10)
    private ReviewerType reviewedByType;

    @Column(name = "reviewed_by")
    private Long reviewedBy;

    @Column(name = "reviewed_at")
    private Instant reviewedAt;

    @Column(name = "created_at", nullable = false, updatable = false)
    private Instant createdAt;

    protected FraudAssessment() {
    }

    public FraudAssessment(Long transactionId, int score, FraudDecision decision,
                           List<TriggeredRule> triggeredRules, Instant createdAt) {
        this.transactionId = transactionId;
        this.score = score;
        this.decision = decision;
        this.triggeredRules = List.copyOf(triggeredRules);
        this.createdAt = createdAt;
    }

    /** Records who resolved a held transfer. reviewerId is null for SYSTEM (expiry job). */
    public void recordReview(ReviewOutcome outcome, ReviewerType reviewerType, Long reviewerId, Instant at) {
        if (reviewOutcome != null) throw new IllegalStateException("Assessment already reviewed");
        this.reviewOutcome = outcome;
        this.reviewedByType = reviewerType;
        this.reviewedBy = reviewerId;
        this.reviewedAt = at;
    }

    public Long getId() { return id; }
    public Long getTransactionId() { return transactionId; }
    public int getScore() { return score; }
    public FraudDecision getDecision() { return decision; }
    public List<TriggeredRule> getTriggeredRules() { return triggeredRules; }
    public ReviewOutcome getReviewOutcome() { return reviewOutcome; }
    public ReviewerType getReviewedByType() { return reviewedByType; }
    public Long getReviewedBy() { return reviewedBy; }
    public Instant getReviewedAt() { return reviewedAt; }
    public Instant getCreatedAt() { return createdAt; }
}
