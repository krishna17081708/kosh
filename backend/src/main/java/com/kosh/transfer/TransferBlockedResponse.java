package com.kosh.transfer;

import java.time.Instant;

/**
 * Body of 422 TRANSFER_BLOCKED (D18, D19): the usual error shape {code, message, timestamp} plus the reference,
 * so the user can quote it to support. No score and no rule names: telling a fraudster which rule fired teaches
 * them how to stay under it. timestamp is the transaction's time, so a replay returns an identical body (D7).
 */
public record TransferBlockedResponse(String code, String message, String reference, Instant timestamp) {

    static TransferBlockedResponse of(TransferResponse blocked) {
        return new TransferBlockedResponse("TRANSFER_BLOCKED",
                "This transfer can't be completed. Contact support with reference " + blocked.reference() + ".",
                blocked.reference(), blocked.createdAt());
    }
}
