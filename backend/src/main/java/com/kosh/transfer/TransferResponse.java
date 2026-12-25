package com.kosh.transfer;

import com.kosh.ledger.TransactionStatus;

import java.math.BigDecimal;

/** What the sender sees. No recipient balance or status: never reveal another user's account (D20). */
public record TransferResponse(String reference, TransactionStatus status, BigDecimal amount,
                               String recipientEmail, String note) {
}
