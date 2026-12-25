package com.kosh.admin;

import com.kosh.auth.AuthenticatedUser;
import com.kosh.common.PageResponse;
import com.kosh.fraud.HoldReviewService;
import com.kosh.fraud.HoldReviewService.HoldResolution;
import com.kosh.fraud.ReviewOutcome;
import com.kosh.fraud.ReviewerType;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * Admin review of held transfers (PLAN §9). ADMIN-only through the /api/admin/** rule in SecurityConfig, so a
 * USER gets 403 in the filter chain before this class runs. The reviewer id comes from the verified token, never
 * from the request: the audit trail can't be forged by the client.
 *
 * No Idempotency-Key here: resolving is naturally idempotent. A retried approve finds the hold already
 * COMPLETED and gets 409 ALREADY_RESOLVED, and no money moves twice.
 */
@RestController
@RequestMapping("/api/admin/fraud")
public class AdminFraudController {

    private final HoldReviewService holdReviewService;
    private final AdminFraudService adminFraudService;

    public AdminFraudController(HoldReviewService holdReviewService, AdminFraudService adminFraudService) {
        this.holdReviewService = holdReviewService;
        this.adminFraudService = adminFraudService;
    }

    /** Held transfers waiting for a decision, oldest (closest to expiry) first. */
    @GetMapping("/queue")
    public PageResponse<AdminFraudService.QueueItem> queue(@RequestParam(defaultValue = "0") int page,
                                                           @RequestParam(defaultValue = "20") int size) {
        return adminFraudService.queue(page, size);
    }

    @GetMapping("/stats")
    public AdminFraudService.FraudStats stats() {
        return adminFraudService.stats();
    }

    @PostMapping("/{reference}/approve")
    public HoldResolution approve(@AuthenticationPrincipal AuthenticatedUser admin, @PathVariable String reference) {
        return holdReviewService.resolve(reference, ReviewOutcome.APPROVED, ReviewerType.ADMIN, admin.id());
    }

    @PostMapping("/{reference}/reject")
    public HoldResolution reject(@AuthenticationPrincipal AuthenticatedUser admin, @PathVariable String reference) {
        return holdReviewService.resolve(reference, ReviewOutcome.REJECTED, ReviewerType.ADMIN, admin.id());
    }
}
