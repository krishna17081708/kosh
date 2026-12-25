package com.kosh.fraud;

import com.kosh.common.ApiException;
import com.kosh.ledger.LedgerTransactionRepository;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.data.domain.PageRequest;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

import java.time.Clock;
import java.time.Instant;
import java.util.List;

/**
 * Refunds holds nobody reviewed within 48 h (PLAN §6, D12): money is never stuck, and a hold is never
 * auto-APPROVED (silence must not let a suspicious transfer through).
 *
 * Deliberately NOT @Transactional: each hold is resolved by HoldReviewService.resolve in ITS OWN transaction.
 *   - One bad hold can't roll back the others.
 *   - Locks are held for one hold at a time, not for the whole batch, so transfers aren't blocked behind the job.
 * Racing an admin (or a second app instance running the same job) is safe: resolve() locks the row and re-checks
 * the status, so the loser gets ALREADY_RESOLVED, which we simply skip.
 */
@Component
public class HoldExpiryJob {

    private static final Logger log = LoggerFactory.getLogger(HoldExpiryJob.class);

    private final LedgerTransactionRepository transactions;
    private final HoldReviewService holdReview;
    private final HoldProperties properties;
    private final Clock clock;

    public HoldExpiryJob(LedgerTransactionRepository transactions, HoldReviewService holdReview,
                         HoldProperties properties, Clock clock) {
        this.transactions = transactions;
        this.holdReview = holdReview;
        this.properties = properties;
        this.clock = clock;
    }

    /** Every 15 min (PLAN §6). fixedDelay: the next run starts 15 min after this one ENDS, so runs never overlap. */
    @Scheduled(fixedDelayString = "${kosh.holds.check-every}", initialDelayString = "${kosh.holds.check-every}")
    public void run() {
        int expired = expireDueHolds();
        if (expired > 0) log.info("Hold expiry: refunded {} hold(s)", expired);
    }

    /** One batch per run (bounded work per run); anything left over is picked up 15 min later. */
    public int expireDueHolds() {
        Instant cutoff = clock.instant().minus(properties.expireAfter());
        List<String> due = transactions.findHoldReferencesCreatedBefore(cutoff, PageRequest.of(0, properties.batchSize()));
        int expired = 0;
        for (String reference : due) {
            try {
                holdReview.resolve(reference, ReviewOutcome.EXPIRED, ReviewerType.SYSTEM, null);
                expired++;
            } catch (ApiException e) {
                if (!"ALREADY_RESOLVED".equals(e.getCode())) log.warn("Hold {} not expired: {}", reference, e.getCode());
                // ALREADY_RESOLVED: an admin resolved it between our query and our lock. Nothing to do.
            } catch (RuntimeException e) {
                // Log and continue: one broken hold must not stop the refunds of all the others.
                log.error("Hold {} could not be expired", reference, e);
            }
        }
        return expired;
    }
}
