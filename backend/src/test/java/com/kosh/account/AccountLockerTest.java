package com.kosh.account;

import com.kosh.TestcontainersConfig;
import org.springframework.context.annotation.Import;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.transaction.IllegalTransactionStateException;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

@Import(TestcontainersConfig.class) // throwaway MySQL in Docker
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.NONE)
class AccountLockerTest {

    @Autowired private AccountLocker locker;
    @Autowired private SystemAccounts systemAccounts;

    @Test
    void walletsAscendingThenFundingThenHoldWhateverTheInputOrder() {
        // funding = 1, hold = 2: the lowest ids, yet they must come LAST.
        assertEquals(List.of(7L, 42L, 1L), AccountLocker.lockOrder(List.of(1L, 42L, 7L), 1L, 2L));
        assertEquals(List.of(7L, 42L, 2L), AccountLocker.lockOrder(List.of(2L, 42L, 7L, 42L), 1L, 2L));
    }

    @Test
    void lockingOutsideATransactionIsRefused() {
        // No @Transactional on this test: a lock here would be released immediately, so it must fail loudly.
        assertThrows(IllegalTransactionStateException.class,
                () -> locker.lock(List.of(systemAccounts.fundingAccountId())));
    }
}
