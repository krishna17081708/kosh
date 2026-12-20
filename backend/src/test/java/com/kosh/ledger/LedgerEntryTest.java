package com.kosh.ledger;

import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;
import java.math.BigDecimal;
import java.time.Instant;

public class LedgerEntryTest {
    @Test
    void zeroAmountIsRejected(){
        assertThrows(IllegalArgumentException.class, () -> {
            LedgerEntry ledgerEntry = new LedgerEntry(1L,10L,new BigDecimal("0.00"),new BigDecimal("500.0"), Instant.parse("2026-12-19T10:00:00Z"));
        });
    }
}
