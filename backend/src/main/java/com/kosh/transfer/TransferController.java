package com.kosh.transfer;

import com.kosh.auth.AuthenticatedUser;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Pattern;
import org.springframework.http.HttpStatus;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

@RestController
public class TransferController {

    private final TransferService transferService;

    public TransferController(TransferService transferService) {
        this.transferService = transferService;
    }

    /**
     * 201 for now. From milestone 5 the status depends on the fraud decision (201 / 202 / 422, D19),
     * and then this becomes a ResponseEntity: the status is decided at runtime.
     */
    @PostMapping("/api/transfers")
    @ResponseStatus(HttpStatus.CREATED)
    public TransferResponse transfer(@AuthenticationPrincipal AuthenticatedUser user,
                                     // Required: a missing header is a 400 before any money logic runs.
                                     // The client makes a NEW key per send and reuses it only for retries (D4).
                                     @RequestHeader("Idempotency-Key") @Pattern(regexp = "[A-Za-z0-9_-]{8,64}")
                                     String idempotencyKey,
                                     @Valid @RequestBody TransferRequest request) {
        return transferService.execute(user.id(), idempotencyKey, request);
    }
}
