package com.kosh.account;

import org.junit.jupiter.api.Test;

import java.math.BigDecimal;
import java.time.Instant;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

/** Plain unit test of the balance rules: no Spring, no database. */
class AccountTest {

    @Test
    void walletCannotGoNegativeButFundingAccountCan() {
        Account wallet = Account.walletFor(1L, Instant.now());
        wallet.apply(new BigDecimal("100.00"));

        assertThrows(IllegalStateException.class, () -> wallet.apply(new BigDecimal("-100.01")));
        assertEquals(0, wallet.getBalance().compareTo(new BigDecimal("100.00")), "failed apply must not change the balance");

        Account funding = Account.system(AccountType.SYSTEM_FUNDING, Instant.now());
        assertEquals(0, funding.apply(new BigDecimal("-1000.00")).compareTo(new BigDecimal("-1000.00")));
    }

    @Test
    void moreThanTwoDecimalsIsRejectedNotRounded() {
        Account wallet = Account.walletFor(1L, Instant.now());

        assertThrows(ArithmeticException.class, () -> wallet.apply(new BigDecimal("0.005")));
        assertEquals(0, wallet.getBalance().signum());
    }
}
