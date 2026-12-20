package com.kosh.ledger;

import org.junit.jupiter.api.Test;

import java.math.BigDecimal;
import java.time.Instant;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

/** Plain unit tests (no Spring, no database) for the forward-only status rule (decision D3). */
class LedgerTransactionTest {

    private final Instant now = Instant.parse("2026-12-19T10:00:00Z");

    private LedgerTransaction transferWithStatus(TransactionStatus status) {
        return new LedgerTransaction("KSH-1", 1L, TransactionType.TRANSFER, status,
                new BigDecimal("100.00"), 10L, 2L, now);
    }

    @Test
    void heldTransferCanBeApproved() {
        LedgerTransaction tx = transferWithStatus(TransactionStatus.PENDING_REVIEW);
        tx.resolve(TransactionStatus.COMPLETED, now);
        assertEquals(TransactionStatus.COMPLETED, tx.getStatus());
        assertEquals(now, tx.getResolvedAt());
    }

    @Test
    void heldTransferCanBeRejected() {
        LedgerTransaction tx = transferWithStatus(TransactionStatus.PENDING_REVIEW);
        tx.resolve(TransactionStatus.REJECTED, now);
        assertEquals(TransactionStatus.REJECTED, tx.getStatus());
    }

    @Test
    void resolvingTwiceIsRefused() {
        LedgerTransaction tx = transferWithStatus(TransactionStatus.PENDING_REVIEW);
        tx.resolve(TransactionStatus.COMPLETED, now);
        assertThrows(IllegalStateException.class, () -> tx.resolve(TransactionStatus.REJECTED, now));
    }

    @Test
    void completedTransferCannotBeResolved() {
        LedgerTransaction tx = transferWithStatus(TransactionStatus.COMPLETED);
        assertThrows(IllegalStateException.class, () -> tx.resolve(TransactionStatus.REJECTED, now));
    }

    @Test
    void holdCannotMoveToBlocked() {
        LedgerTransaction tx = transferWithStatus(TransactionStatus.PENDING_REVIEW);
        assertThrows(IllegalArgumentException.class, () -> tx.resolve(TransactionStatus.BLOCKED, now));
        assertEquals(TransactionStatus.PENDING_REVIEW, tx.getStatus()); // unchanged after a refused move
    }
}
