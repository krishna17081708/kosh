package com.kosh.admin;

import com.kosh.category.Category;
import com.kosh.common.PageResponse;
import com.kosh.ledger.LedgerTransaction;
import com.kosh.ledger.LedgerTransactionRepository;
import com.kosh.ledger.TransactionStatus;
import com.kosh.ledger.TransactionType;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.Map;

/**
 * Every transaction in the system, for admins (PLAN §9). Unlike the user history there is no visibility rule:
 * admins see holds, blocked attempts and the internal HOLD_RELEASE / HOLD_REFUND rows too.
 */
@Service
public class AdminTransactionService {

    private static final int MAX_PAGE_SIZE = 100;

    private final LedgerTransactionRepository transactions;
    private final AccountLabels labels;

    AdminTransactionService(LedgerTransactionRepository transactions, AccountLabels labels) {
        this.transactions = transactions;
        this.labels = labels;
    }

    /** status null = all statuses. */
    @Transactional(readOnly = true)
    public PageResponse<AdminTransactionView> list(TransactionStatus status, int page, int size) {
        Page<LedgerTransaction> found = transactions.findAllForAdmin(status,
                PageRequest.of(Math.max(page, 0), Math.clamp(size, 1, MAX_PAGE_SIZE)));
        Map<Long, String> names = labels.of(AccountLabels.accountIdsOf(found.getContent(),
                LedgerTransaction::getFromAccountId, LedgerTransaction::getToAccountId));
        return PageResponse.of(found, t -> new AdminTransactionView(t.getReference(), t.getType(), t.getStatus(),
                t.getAmount(), names.get(t.getFromAccountId()), names.get(t.getToAccountId()), t.getNote(),
                t.getCategory(), t.getCreatedAt(), t.getResolvedAt()));
    }

    public record AdminTransactionView(String reference, TransactionType type, TransactionStatus status,
                                       BigDecimal amount, String from, String to, String note, Category category,
                                       Instant createdAt, Instant resolvedAt) {
    }
}
