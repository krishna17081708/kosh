package com.kosh.fraud;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;

import java.util.Collection;
import java.util.List;
import java.util.Optional;

public interface FraudAssessmentRepository extends JpaRepository<FraudAssessment, Long> {

    /** At most one per transaction: UNIQUE (transaction_id). */
    Optional<FraudAssessment> findByTransactionId(Long transactionId);

    /** One query for a whole page of held transfers (avoids N+1). */
    List<FraudAssessment> findByTransactionIdIn(Collection<Long> transactionIds);

    /** [decision, count] rows: how often the engine said ALLOW / REVIEW / BLOCK. */
    @Query("select a.decision, count(a) from FraudAssessment a group by a.decision")
    List<Object[]> countByDecision();

    /** [outcome, count] rows for resolved holds: APPROVED / REJECTED / EXPIRED. */
    @Query("select a.reviewOutcome, count(a) from FraudAssessment a where a.reviewOutcome is not null group by a.reviewOutcome")
    List<Object[]> countByReviewOutcome();

    /**
     * [rule, hits] rows, most frequent first. triggered_rules is a JSON array like [{"rule":"LARGE_AMOUNT",...}].
     * MySQL's JSON_TABLE turns each array element into a row, so GROUP BY can count rules in the database.
     * Native SQL on purpose: JPQL has no JSON_TABLE. Cost: this query only runs on MySQL 8+.
     */
    @Query(nativeQuery = true, value = """
            SELECT jt.rule_name, COUNT(*) AS hits
            FROM fraud_assessments fa,
                 JSON_TABLE(fa.triggered_rules, '$[*]' COLUMNS (rule_name VARCHAR(40) PATH '$.rule')) jt
            GROUP BY jt.rule_name
            ORDER BY hits DESC, jt.rule_name""")
    List<Object[]> countRuleHits();
}
