package com.kosh.ledger;

import com.kosh.account.AccountRepository;
import com.kosh.account.SystemAccounts;
import com.kosh.fraud.HoldProperties;
import org.springframework.data.domain.PageRequest;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Isolation;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.time.Clock;
import java.time.Instant;
import java.util.List;

/**
 * The 4 ledger invariants of PLAN §4 (D21). "An unchecked invariant is just a hope": tests prove the code keeps
 * them; this proves the DATA still does (after a bug, a manual SQL fix, a bad migration...).
 */
@Service
public class LedgerHealthService {

    private static final PageRequest FIRST_10 = PageRequest.of(0, 10); // enough ids to start investigating

    private final LedgerEntryRepository entries;
    private final LedgerTransactionRepository transactions;
    private final AccountRepository accounts;
    private final SystemAccounts systemAccounts;
    private final HoldProperties holds;
    private final Clock clock;

    public LedgerHealthService(LedgerEntryRepository entries, LedgerTransactionRepository transactions,
                               AccountRepository accounts, SystemAccounts systemAccounts, HoldProperties holds,
                               Clock clock) {
        this.entries = entries;
        this.transactions = transactions;
        this.accounts = accounts;
        this.systemAccounts = systemAccounts;
        this.holds = holds;
        this.clock = clock;
    }

    /**
     * REPEATABLE READ here, although the app runs READ COMMITTED (D23). The 4 checks are separate queries, and
     * transfers keep committing while we run. Under READ COMMITTED, a hold committing BETWEEN "read HOLD's balance"
     * and "sum the pending holds" would show a false mismatch. REPEATABLE READ gives every query in this
     * transaction the same snapshot: one consistent picture, without locking anything (plain reads take no locks).
     * D23 chose READ COMMITTED for the opposite need: fresh reads after taking a lock.
     */
    @Transactional(readOnly = true, isolation = Isolation.REPEATABLE_READ)
    public LedgerHealthReport check() {
        Instant now = clock.instant();

        BigDecimal total = entries.sumAll();
        List<Long> unbalanced = entries.unbalancedTransactionIds(FIRST_10);
        var zeroSum = new InvariantResult("ENTRIES_SUM_TO_ZERO", total.signum() == 0 && unbalanced.isEmpty(),
                "all entries sum to " + total.toPlainString() + "; unbalanced transactions: " + unbalanced);

        List<Long> drifted = entries.accountsWhoseBalanceDiffersFromEntries(FIRST_10);
        var balances = new InvariantResult("BALANCE_EQUALS_ENTRIES", drifted.isEmpty(),
                "accounts whose balance differs from their entries: " + drifted);

        BigDecimal holdBalance = accounts.findById(systemAccounts.holdAccountId()).orElseThrow().getBalance();
        BigDecimal pending = transactions.sumPendingHolds();
        var holdMatches = new InvariantResult("HOLD_EQUALS_PENDING", holdBalance.compareTo(pending) == 0,
                "SYSTEM_HOLD balance " + holdBalance.toPlainString() + ", pending holds " + pending.toPlainString());

        // A hold may legitimately wait 48 h plus up to one job interval before the job sees it.
        long overdue = transactions.countHoldsCreatedBefore(now.minus(holds.expireAfter()).minus(holds.checkEvery()));
        var noStuckHolds = new InvariantResult("NO_OVERDUE_HOLDS", overdue == 0,
                overdue + " hold(s) pending longer than " + holds.expireAfter() + " + " + holds.checkEvery());

        List<InvariantResult> all = List.of(zeroSum, balances, holdMatches, noStuckHolds);
        return new LedgerHealthReport(all.stream().allMatch(InvariantResult::ok), all, now);
    }

    public record InvariantResult(String name, boolean ok, String detail) {
    }

    public record LedgerHealthReport(boolean healthy, List<InvariantResult> invariants, Instant checkedAt) {
    }
}
