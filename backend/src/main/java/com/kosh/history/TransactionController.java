package com.kosh.history;

import com.kosh.auth.AuthenticatedUser;
import com.kosh.common.PageResponse;
import com.kosh.ledger.TransactionType;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/** USER-only (SecurityConfig). The wallet is always the caller's own, from the token: no id in the URL to tamper with. */
@RestController
@RequestMapping("/api/transactions")
public class TransactionController {

    private final TransactionHistoryService history;

    public TransactionController(TransactionHistoryService history) {
        this.history = history;
    }

    /** Newest first. ?type=TOPUP|TRANSFER (optional); an unknown type is a 400 from Spring's enum conversion. */
    @GetMapping
    public PageResponse<TransactionView> list(@AuthenticationPrincipal AuthenticatedUser user,
                                              @RequestParam(required = false) TransactionType type,
                                              @RequestParam(defaultValue = "0") int page,
                                              @RequestParam(defaultValue = "20") int size) {
        return history.list(user.id(), type, page, size);
    }

    @GetMapping("/{reference}")
    public TransactionView one(@AuthenticationPrincipal AuthenticatedUser user, @PathVariable String reference) {
        return history.one(user.id(), reference);
    }
}
