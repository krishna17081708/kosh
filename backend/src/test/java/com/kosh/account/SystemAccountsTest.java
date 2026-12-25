package com.kosh.account;

import com.kosh.TestcontainersConfig;
import org.springframework.context.annotation.Import;
import jakarta.persistence.EntityManager;
import jakarta.persistence.PersistenceException;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.time.Instant;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertThrows;

@Import(TestcontainersConfig.class) // throwaway MySQL in Docker
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.NONE)
@Transactional
class SystemAccountsTest {

    @Autowired SystemAccounts systemAccounts;
    @Autowired AccountRepository accounts;
    @Autowired EntityManager em;

    @Test
    void bothSystemAccountsExistAndAreDistinct() {
        assertNotNull(systemAccounts.fundingAccountId());
        assertNotNull(systemAccounts.holdAccountId());
        assertNotEquals(systemAccounts.fundingAccountId(), systemAccounts.holdAccountId());

        Account hold = accounts.findById(systemAccounts.holdAccountId()).orElseThrow();
        assertEquals(AccountType.SYSTEM_HOLD, hold.getType());
        assertEquals(AccountStatus.ACTIVE, hold.getStatus());
        assertEquals(0, hold.getBalance().compareTo(new BigDecimal("0.00")));
    }

    @Test
    void databaseRejectsASecondHoldAccount() {
        // With IDENTITY ids Hibernate INSERTs immediately on persist, so the unique index can fire there;
        // flush covers the other case. Either way MySQL, not Java, is what refuses the row.
        assertThrows(PersistenceException.class, () -> {
            em.persist(Account.system(AccountType.SYSTEM_HOLD, Instant.now()));
            em.flush();
        });
    }
}
