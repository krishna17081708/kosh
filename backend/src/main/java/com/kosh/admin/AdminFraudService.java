package com.kosh.admin;

import com.kosh.common.PageResponse;
import com.kosh.fraud.FraudAssessment;
import com.kosh.fraud.FraudAssessmentRepository;
import com.kosh.fraud.FraudDecision;
import com.kosh.fraud.HoldProperties;
import com.kosh.fraud.ReviewOutcome;
import com.kosh.fraud.TriggeredRule;
import com.kosh.ledger.LedgerTransaction;
import com.kosh.ledger.LedgerTransactionRepository;
import com.kosh.ledger.TransactionStatus;
import com.kosh.ledger.TransactionType;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.EnumMap;
import java.util.List;
import java.util.Map;
import java.util.function.Function;
import java.util.stream.Collectors;

/** The fraud review queue and fraud statistics for admins (PLAN §9). Admins see rule details; users never do (D18). */
@Service
public class AdminFraudService {

    private static final int MAX_PAGE_SIZE = 100;

    private final LedgerTransactionRepository transactions;
    private final FraudAssessmentRepository assessments;
    private final AccountLabels labels;
    private final HoldProperties holds;

    AdminFraudService(LedgerTransactionRepository transactions, FraudAssessmentRepository assessments,
                      AccountLabels labels, HoldProperties holds) {
        this.transactions = transactions;
        this.assessments = assessments;
        this.labels = labels;
        this.holds = holds;
    }

    /** Held transfers, oldest first. 3 queries per page: holds, their assessments, the account labels. */
    @Transactional(readOnly = true)
    public PageResponse<QueueItem> queue(int page, int size) {
        Page<LedgerTransaction> found = transactions.findByTypeAndStatusOrderByCreatedAtAscIdAsc(
                TransactionType.TRANSFER, TransactionStatus.PENDING_REVIEW,
                PageRequest.of(Math.max(page, 0), Math.clamp(size, 1, MAX_PAGE_SIZE)));
        Map<Long, FraudAssessment> byTx = assessments.findByTransactionIdIn(
                        found.map(LedgerTransaction::getId).toList()).stream()
                .collect(Collectors.toMap(FraudAssessment::getTransactionId, Function.identity()));
        Map<Long, String> names = labels.of(AccountLabels.accountIdsOf(found.getContent(),
                LedgerTransaction::getFromAccountId, LedgerTransaction::getToAccountId));
        return PageResponse.of(found, t -> {
            FraudAssessment a = byTx.get(t.getId());   // every held transfer has one: written in the same transaction
            return new QueueItem(t.getReference(), t.getAmount(), names.get(t.getFromAccountId()),
                    names.get(t.getToAccountId()), t.getNote(), t.getCreatedAt(),
                    t.getCreatedAt().plus(holds.expireAfter()), a.getScore(), a.getTriggeredRules());
        });
    }

    /**
     * Counts over all time, aggregated in MySQL (GROUP BY), so the app never loads every assessment.
     * Every enum value appears, with 0 when nothing matched, so the frontend never has to handle a missing key.
     */
    @Transactional(readOnly = true)
    public FraudStats stats() {
        Map<FraudDecision, Long> decisions = new EnumMap<>(FraudDecision.class);
        for (FraudDecision d : FraudDecision.values()) decisions.put(d, 0L);
        for (Object[] row : assessments.countByDecision()) decisions.put((FraudDecision) row[0], (Long) row[1]);

        Map<ReviewOutcome, Long> outcomes = new EnumMap<>(ReviewOutcome.class);
        for (ReviewOutcome o : ReviewOutcome.values()) outcomes.put(o, 0L);
        for (Object[] row : assessments.countByReviewOutcome()) outcomes.put((ReviewOutcome) row[0], (Long) row[1]);

        // Native query: MySQL hands back its own types (String, BIGINT as Long), so go through Number to be safe.
        List<RuleHits> rules = assessments.countRuleHits().stream()
                .map(r -> new RuleHits((String) r[0], ((Number) r[1]).longValue())).toList();
        return new FraudStats(decisions, outcomes, rules);
    }

    public record QueueItem(String reference, BigDecimal amount, String from, String to, String note,
                            Instant createdAt, Instant expiresAt, int score, List<TriggeredRule> triggeredRules) {
    }

    public record FraudStats(Map<FraudDecision, Long> decisions, Map<ReviewOutcome, Long> reviewOutcomes,
                             List<RuleHits> topRules) {
    }

    public record RuleHits(String rule, long hits) {
    }
}
