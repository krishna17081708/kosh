package com.kosh.ledger;

import java.math.BigDecimal;
import java.math.RoundingMode;

/**
 * One side of a posting: "this account changes by this signed amount".
 * A top-up of 1000 is two legs: (FUNDING, -1000.00) and (wallet, +1000.00).
 */
public record Leg(Long accountId, BigDecimal amount) {

    public Leg {
        if (accountId == null) throw new IllegalArgumentException("A leg needs an account");
        if (amount.signum() == 0) throw new IllegalArgumentException("A leg cannot be zero");
        // Fail here, before any account is touched, if rounding would be needed (D16).
        amount = amount.setScale(2, RoundingMode.UNNECESSARY);
    }

    public static Leg debit(Long accountId, BigDecimal amount) { return new Leg(accountId, amount.negate()); }
    public static Leg credit(Long accountId, BigDecimal amount) { return new Leg(accountId, amount); }
}
