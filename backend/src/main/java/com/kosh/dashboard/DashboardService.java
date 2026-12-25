package com.kosh.dashboard;

import com.kosh.account.AccountRepository;
import com.kosh.category.Category;
import com.kosh.common.ApiException;
import com.kosh.history.TransactionHistoryService;
import com.kosh.history.TransactionView;
import com.kosh.history.TransactionView.Direction;
import com.kosh.ledger.LedgerTransactionRepository;
import com.kosh.ledger.TransactionStatus;
import com.kosh.ledger.TransactionType;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Isolation;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.EnumMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Numbers for the dashboard (PLAN §9): balance, money on hold, daily money in/out, and spending by category.
 *
 * Grouping by DAY happens here in Java, not in SQL: the day must be the Asia/Kolkata calendar day (D10, D11), and
 * MySQL's CONVERT_TZ with named zones needs time-zone tables that a default MySQL install doesn't have.
 * Cost: up to `days` worth of the user's rows are loaded into memory; bounded by MAX_DAYS and the daily limits.
 */
@Service
public class DashboardService {

    static final int MAX_DAYS = 90;
    private static final List<TransactionStatus> ON_HOLD = List.of(TransactionStatus.PENDING_REVIEW);

    private final TransactionHistoryService history;
    private final AccountRepository accounts;
    private final LedgerTransactionRepository transactions;
    private final Clock clock;

    public DashboardService(TransactionHistoryService history, AccountRepository accounts,
                            LedgerTransactionRepository transactions, Clock clock) {
        this.history = history;
        this.accounts = accounts;
        this.transactions = transactions;
        this.clock = clock;
    }

    /**
     * REPEATABLE READ: balance, on-hold total and rows are separate queries; one snapshot makes them agree even while
     * transfers commit (same reasoning as LedgerHealthService). Plain reads take no locks, so nothing waits on this.
     */
    @Transactional(readOnly = true, isolation = Isolation.REPEATABLE_READ)
    public DashboardSummary summary(Long userId, int days) {
        if (days < 1 || days > MAX_DAYS) {
            throw new ApiException("VALIDATION_FAILED", HttpStatus.BAD_REQUEST, "days must be between 1 and " + MAX_DAYS);
        }
        ZoneId zone = clock.getZone();
        LocalDate today = LocalDate.now(clock);
        LocalDate first = today.minusDays(days - 1L);
        Instant from = first.atStartOfDay(zone).toInstant();

        var wallet = accounts.findByUserId(userId)
                .orElseThrow(() -> new ApiException("USER_NOT_FOUND", HttpStatus.NOT_FOUND, "No wallet for this user"));
        BigDecimal onHold = transactions.sumOutgoingSince(wallet.getId(), TransactionType.TRANSFER, ON_HOLD, Instant.EPOCH);

        // Every day in the range, even empty ones: a chart needs a continuous x-axis.
        Map<LocalDate, BigDecimal[]> byDay = new LinkedHashMap<>();
        for (LocalDate d = first; !d.isAfter(today); d = d.plusDays(1)) {
            byDay.put(d, new BigDecimal[] {BigDecimal.ZERO, BigDecimal.ZERO});
        }
        Map<Category, BigDecimal> spending = new EnumMap<>(Category.class);

        for (TransactionView t : history.since(userId, from)) {
            // Money that really moved only: a held, blocked or rejected transfer is not "spent".
            if (t.status() != TransactionStatus.COMPLETED) continue;
            BigDecimal[] totals = byDay.get(LocalDate.ofInstant(t.createdAt(), zone));
            if (totals == null) continue; // created "after today" can't happen with one clock; be defensive
            if (t.direction() == Direction.IN) {
                totals[0] = totals[0].add(t.amount());
            } else {
                totals[1] = totals[1].add(t.amount());
                Category c = t.category() == null ? Category.OTHER : t.category();
                spending.merge(c, t.amount(), BigDecimal::add);
            }
        }

        List<DailyTotals> series = new ArrayList<>();
        byDay.forEach((day, totals) -> series.add(new DailyTotals(day, totals[0], totals[1])));
        List<CategoryTotal> categories = spending.entrySet().stream()
                .sorted(Map.Entry.<Category, BigDecimal>comparingByValue().reversed())
                .map(e -> new CategoryTotal(e.getKey(), e.getValue())).toList();
        return new DashboardSummary(wallet.getBalance(), onHold, days, series, categories);
    }

    public record DailyTotals(LocalDate date, BigDecimal moneyIn, BigDecimal moneyOut) {
    }

    public record CategoryTotal(Category category, BigDecimal amount) {
    }

    /** Lists, not maps, in the JSON: their order (by day, by amount) is part of the answer. */
    public record DashboardSummary(BigDecimal balance, BigDecimal onHold, int days, List<DailyTotals> daily,
                                   List<CategoryTotal> spendingByCategory) {
    }
}
