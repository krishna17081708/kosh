package com.kosh.ledger;

import com.kosh.TestcontainersConfig;
import org.springframework.context.annotation.Import;
import com.kosh.TestData;
import com.kosh.account.Account;
import com.kosh.account.AccountLocker;
import com.kosh.account.AccountRepository;
import com.kosh.account.SystemAccounts;
import com.kosh.auth.AuthService;
import com.kosh.auth.RegisterRequest;
import jakarta.persistence.EntityManager;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;

@Import(TestcontainersConfig.class) // throwaway MySQL in Docker
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.NONE)
@Transactional
class LedgerServiceTest {

    @Autowired private LedgerService ledger;
    @Autowired private AccountLocker locker;
    @Autowired private SystemAccounts system;
    @Autowired private AccountRepository accounts;
    @Autowired private LedgerEntryRepository entries;
    @Autowired private AuthService authService;
    @Autowired private EntityManager em;

    private static final BigDecimal THOUSAND = new BigDecimal("1000.00");

    private Long newWallet() {
        Long userId = authService.register(
                new RegisterRequest("Asha Rao", TestData.uniqueEmail("asha"), "correct-horse-42")).getId();
        return accounts.findByUserId(userId).orElseThrow().getId();
    }

    private static LedgerTransaction topUp(Long walletId, Long fundingId) {
        return new LedgerTransaction("KSH-" + UUID.randomUUID(), null, TransactionType.TOPUP,
                TransactionStatus.COMPLETED, THOUSAND, fundingId, walletId, Instant.now());
    }

    @Test
    void topUpPostingWritesTwoEntriesThatSumToZeroAndUpdatesBothBalances() {
        Long walletId = newWallet();
        Long fundingId = system.fundingAccountId();
        Map<Long, Account> locked = locker.lock(List.of(walletId, fundingId));
        BigDecimal fundingBefore = locked.get(fundingId).getBalance();

        LedgerTransaction tx = topUp(walletId, fundingId);
        ledger.post(tx, List.of(Leg.debit(fundingId, THOUSAND), Leg.credit(walletId, THOUSAND)), locked);

        em.flush();  // send the INSERTs and the balance UPDATEs (dirty checking) to MySQL
        em.clear();  // forget the cached objects, so the reads below come from the database

        List<LedgerEntry> written = entries.findByTransactionId(tx.getId());
        assertEquals(2, written.size());
        BigDecimal sum = written.stream().map(LedgerEntry::getAmount).reduce(BigDecimal.ZERO, BigDecimal::add);
        assertEquals(0, sum.signum(), "a transaction's entries must sum to zero");

        assertEquals(0, accounts.findById(walletId).orElseThrow().getBalance().compareTo(THOUSAND));
        assertEquals(0, accounts.findById(fundingId).orElseThrow().getBalance()
                .compareTo(fundingBefore.subtract(THOUSAND)));
        LedgerEntry walletEntry = written.stream().filter(e -> e.getAccountId().equals(walletId)).findFirst().orElseThrow();
        assertEquals(0, walletEntry.getBalanceAfter().compareTo(THOUSAND));
    }

    @Test
    void refusesUnbalancedOrUnlockedPostingsBeforeWritingAnything() {
        Long walletId = newWallet();
        Long fundingId = system.fundingAccountId();
        Map<Long, Account> locked = locker.lock(List.of(walletId, fundingId));

        LedgerTransaction unbalanced = topUp(walletId, fundingId);
        assertThrows(IllegalArgumentException.class, () -> ledger.post(unbalanced,
                List.of(Leg.debit(fundingId, THOUSAND), Leg.credit(walletId, new BigDecimal("999.99"))), locked));
        assertNull(unbalanced.getId(), "nothing may be saved when the legs don't balance");

        Map<Long, Account> onlyWallet = Map.of(walletId, locked.get(walletId));
        LedgerTransaction unlocked = topUp(walletId, fundingId);
        assertThrows(IllegalStateException.class, () -> ledger.post(unlocked,
                List.of(Leg.debit(fundingId, THOUSAND), Leg.credit(walletId, THOUSAND)), onlyWallet));
        assertNull(unlocked.getId());
    }
}
