package com.kosh.transfer;

import com.kosh.ledger.TransactionStatus;

import java.math.BigDecimal;
import java.time.Instant;

/**
 * What the sender sees. No recipient balance or status: never reveal another user's account (D20).
 * createdAt is the transaction's own time, so a replay is identical to the original response (D7).
 */
public record TransferResponse(String reference, TransactionStatus status, BigDecimal amount,
                               String recipientEmail, String note, Instant createdAt) {
}
