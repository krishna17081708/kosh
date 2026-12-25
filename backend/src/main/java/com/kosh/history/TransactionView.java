package com.kosh.history;

import com.kosh.category.Category;
import com.kosh.ledger.TransactionStatus;
import com.kosh.ledger.TransactionType;

import java.math.BigDecimal;
import java.time.Instant;

/**
 * One row of a user's history, from THEIR point of view. amount is always positive; direction says which way.
 * counterpartyEmail is the other user (null for a top-up). Never the other user's balance or status (D20).
 */
public record TransactionView(String reference, TransactionType type, Direction direction, TransactionStatus status,
                              BigDecimal amount, String counterpartyEmail, String note, Category category,
                              Instant createdAt, Instant resolvedAt) {

    public enum Direction { IN, OUT }
}
