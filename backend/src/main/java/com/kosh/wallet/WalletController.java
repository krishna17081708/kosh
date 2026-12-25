package com.kosh.wallet;

import com.kosh.auth.AuthenticatedUser;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Pattern;
import org.springframework.http.HttpStatus;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/wallet")
public class WalletController {

    private final TopUpService topUpService;

    public WalletController(TopUpService topUpService) {
        this.topUpService = topUpService;
    }

    /** Always 201: a new top-up, or a replay of one, which returns the original status (D7). */
    @PostMapping("/topup")
    @ResponseStatus(HttpStatus.CREATED)
    public TopUpResponse topUp(@AuthenticationPrincipal AuthenticatedUser user,
                               // Same rule as transfers (PLAN §9, D4): required; new key per top-up, reused on retry.
                               @RequestHeader("Idempotency-Key") @Pattern(regexp = "[A-Za-z0-9_-]{8,64}")
                               String idempotencyKey,
                               @Valid @RequestBody TopUpRequest request) {
        return topUpService.topUp(user.id(), idempotencyKey, request.amount());
    }
}
