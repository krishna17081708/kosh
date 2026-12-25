package com.kosh.fraud;

import org.springframework.data.jpa.repository.JpaRepository;

import java.util.Optional;

public interface FraudAssessmentRepository extends JpaRepository<FraudAssessment, Long> {

    /** At most one per transaction: UNIQUE (transaction_id). */
    Optional<FraudAssessment> findByTransactionId(Long transactionId);
}
