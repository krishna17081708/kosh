package com.kosh.transfer;

import com.kosh.auth.AuthenticatedUser;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Pattern;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RestController;

@RestController
public class TransferController {

    private final TransferFacade transferFacade;

    public TransferController(TransferFacade transferFacade) {
        this.transferFacade = transferFacade;
    }

    /**
     * The HTTP status now depends on the fraud decision (D19), so it is chosen at runtime with ResponseEntity
     * instead of a fixed @ResponseStatus:
     *   COMPLETED → 201 Created · PENDING_REVIEW → 202 Accepted (taken, not finished) · BLOCKED → 422.
     * A replay returns the original status (TransferService.replay), so it maps to the original HTTP code too.
     */
    @PostMapping("/api/transfers")
    public ResponseEntity<?> transfer(@AuthenticationPrincipal AuthenticatedUser user,
                                      // Required: a missing header is a 400 before any money logic runs.
                                      // The client makes a NEW key per send and reuses it only for retries (D4).
                                      @RequestHeader("Idempotency-Key") @Pattern(regexp = "[A-Za-z0-9_-]{8,64}")
                                      String idempotencyKey,
                                      @Valid @RequestBody TransferRequest request) {
        TransferResponse result = transferFacade.transfer(user.id(), idempotencyKey, request);
        return switch (result.status()) {
            case COMPLETED -> ResponseEntity.status(HttpStatus.CREATED).body(result);
            case PENDING_REVIEW -> ResponseEntity.status(HttpStatus.ACCEPTED).body(result);
            case BLOCKED -> ResponseEntity.status(HttpStatus.UNPROCESSABLE_CONTENT).body(TransferBlockedResponse.of(result));
            case REJECTED -> throw new IllegalStateException("A new transfer is never REJECTED: " + result.reference());
        };
    }
}
