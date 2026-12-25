package com.kosh;

import org.springframework.context.annotation.Import;
import com.kosh.account.Account;
import com.kosh.account.AccountType;
import com.kosh.account.SystemAccounts;
import com.kosh.category.Category;
import com.kosh.fraud.FraudAssessment;
import com.kosh.fraud.FraudDecision;
import com.kosh.fraud.TriggeredRule;
import com.kosh.ledger.LedgerEntry;
import com.kosh.ledger.LedgerTransaction;
import com.kosh.ledger.TransactionStatus;
import com.kosh.ledger.TransactionType;
import com.kosh.user.Role;
import com.kosh.user.User;
import jakarta.persistence.EntityManager;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;

/**
 * Round-trip test: write one of each entity to MySQL, clear Hibernate's cache, read them back.
 * Proves the mappings work for real INSERT/SELECT, not just schema validation.
 * {@code @Transactional} on a test rolls everything back afterwards, so no rows are left behind.
 */
@Import(TestcontainersConfig.class) // throwaway MySQL in Docker
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.NONE)
@Transactional
class EntityMappingTest {

    @Autowired
    EntityManager em;

    @Autowired
    SystemAccounts systemAccounts;

    // DATETIME(6) keeps microseconds, so compare at that precision
    private final Instant now = Instant.now().truncatedTo(ChronoUnit.MICROS);

    @Test
    void allEntitiesRoundTripThroughMySql() {
        User user = new User("Test User", "roundtrip@example.com", "hash", Role.USER, now);
        em.persist(user);
        Account wallet = Account.walletFor(user.getId(), now);
        em.persist(wallet);

        LedgerTransaction tx = new LedgerTransaction("KSH-test-1", user.getId(), TransactionType.TOPUP,
                TransactionStatus.COMPLETED, new BigDecimal("500.00"), systemAccounts.fundingAccountId(), wallet.getId(), now);
        tx.recordRequest("key-1", "a".repeat(64));
        tx.describe("first top-up", Category.OTHER);
        em.persist(tx);
        em.persist(new LedgerEntry(tx.getId(), systemAccounts.fundingAccountId(), new BigDecimal("-500.00"), new BigDecimal("-500.00"), now));
        em.persist(new LedgerEntry(tx.getId(), wallet.getId(), new BigDecimal("500.00"), new BigDecimal("500.00"), now));
        em.persist(new FraudAssessment(tx.getId(), 60, FraudDecision.REVIEW,
                List.of(new TriggeredRule("LARGE_AMOUNT", 35, "₹40,000 vs avg ₹800"),
                        new TriggeredRule("NEW_RECIPIENT_LARGE", 25, "first transfer to recipient")), now));

        em.flush(); // send all INSERTs to MySQL now (constraints are checked here)
        em.clear(); // forget cached objects, so the reads below really come from the database

        Account loadedWallet = em.find(Account.class, wallet.getId());
        assertEquals(0, loadedWallet.getBalance().compareTo(new BigDecimal("0.00")));
        assertEquals(AccountType.USER_WALLET, loadedWallet.getType());

        LedgerTransaction loadedTx = em.find(LedgerTransaction.class, tx.getId());
        assertEquals(0, loadedTx.getAmount().compareTo(new BigDecimal("500.00")));
        assertEquals(now, loadedTx.getCreatedAt());
        assertEquals(Category.OTHER, loadedTx.getCategory());

        BigDecimal entrySum = em.createQuery(
                        "select sum(e.amount) from LedgerEntry e where e.transactionId = :id", BigDecimal.class)
                .setParameter("id", tx.getId())
                .getSingleResult();
        assertEquals(0, entrySum.compareTo(new BigDecimal("0"))); // double-entry: the two entries cancel out

        FraudAssessment loadedFa = em.createQuery(
                        "select f from FraudAssessment f where f.transactionId = :id", FraudAssessment.class)
                .setParameter("id", tx.getId())
                .getSingleResult();
        assertEquals(List.of(new TriggeredRule("LARGE_AMOUNT", 35, "₹40,000 vs avg ₹800"),
                        new TriggeredRule("NEW_RECIPIENT_LARGE", 25, "first transfer to recipient")), loadedFa.getTriggeredRules());
    }
}
