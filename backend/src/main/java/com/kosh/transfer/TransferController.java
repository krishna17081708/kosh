package com.kosh.transfer;

import com.kosh.auth.AuthenticatedUser;
import jakarta.validation.Valid;
import org.springframework.http.HttpStatus;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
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
                                     @Valid @RequestBody TransferRequest request) {
        return transferService.execute(user.id(), request);
    }
}
