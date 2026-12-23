package com.kosh.wallet;

import com.kosh.auth.AuthenticatedUser;
import jakarta.validation.Valid;
import org.springframework.http.HttpStatus;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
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

    /** Always 201 on success (a new transaction was created), so @ResponseStatus is enough. */
    @PostMapping("/topup")
    @ResponseStatus(HttpStatus.CREATED)
    public TopUpResponse topUp(@AuthenticationPrincipal AuthenticatedUser user, @Valid @RequestBody TopUpRequest request) {
        return topUpService.topUp(user.id(), request.amount());
    }
}
