package com.kosh.wallet;

import com.kosh.ledger.TransactionStatus;

import java.math.BigDecimal;

public record TopUpResponse(String reference, BigDecimal amount, BigDecimal balance, TransactionStatus status) {
}
