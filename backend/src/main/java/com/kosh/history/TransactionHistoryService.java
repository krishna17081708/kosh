package com.kosh.history;

import com.kosh.account.Account;
import com.kosh.account.AccountRepository;
import com.kosh.common.ApiException;
import com.kosh.common.PageResponse;
import com.kosh.history.TransactionView.Direction;
import com.kosh.ledger.LedgerTransaction;
import com.kosh.ledger.LedgerTransactionRepository;
import com.kosh.ledger.TransactionType;
import com.kosh.user.User;
import com.kosh.user.UserRepository;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Instant;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.stream.Collectors;

/** A user's own transactions (PLAN §9). Visibility rules live in one place: LedgerTransactionRepository.VISIBLE_TO_WALLET. */
@Service
public class TransactionHistoryService {

    private static final int MAX_PAGE_SIZE = 100;

    private final LedgerTransactionRepository transactions;
    private final AccountRepository accounts;
    private final UserRepository users;

    public TransactionHistoryService(LedgerTransactionRepository transactions, AccountRepository accounts,
                                     UserRepository users) {
        this.transactions = transactions;
        this.accounts = accounts;
        this.users = users;
    }

    @Transactional(readOnly = true)
    public PageResponse<TransactionView> list(Long userId, TransactionType type, int page, int size) {
        Long walletId = walletOf(userId);
        Page<LedgerTransaction> found = transactions.findVisibleToWallet(walletId, type,
                PageRequest.of(Math.max(page, 0), Math.clamp(size, 1, MAX_PAGE_SIZE)));
        Map<Long, String> emails = counterpartyEmails(found.getContent(), walletId);
        return PageResponse.of(found, t -> view(t, walletId, emails));
    }

    /**
     * 404, not 403, for "exists but not yours" and for a hold the receiver may not see yet. A 403 would confirm
     * that the reference exists, and for a receiver it would reveal a pending hold (D14).
     */
    @Transactional(readOnly = true)
    public TransactionView one(Long userId, String reference) {
        Long walletId = walletOf(userId);
        LedgerTransaction t = transactions.findVisibleByReference(walletId, reference)
                .orElseThrow(() -> new ApiException("TRANSACTION_NOT_FOUND", HttpStatus.NOT_FOUND, "No such transaction"));
        return view(t, walletId, counterpartyEmails(List.of(t), walletId));
    }

    @Transactional(readOnly = true)
    public List<TransactionView> since(Long userId, Instant from) {
        Long walletId = walletOf(userId);
        List<LedgerTransaction> found = transactions.findVisibleSince(walletId, from);
        Map<Long, String> emails = counterpartyEmails(found, walletId);
        return found.stream().map(t -> view(t, walletId, emails)).toList();
    }

    Long walletOf(Long userId) {
        return accounts.findWalletIdByUserId(userId)
                .orElseThrow(() -> new ApiException("USER_NOT_FOUND", HttpStatus.NOT_FOUND, "No wallet for this user"));
    }

    private static TransactionView view(LedgerTransaction t, Long walletId, Map<Long, String> emailByAccount) {
        boolean out = t.getFromAccountId().equals(walletId);
        Long other = out ? t.getToAccountId() : t.getFromAccountId();
        return new TransactionView(t.getReference(), t.getType(), out ? Direction.OUT : Direction.IN, t.getStatus(),
                t.getAmount(), emailByAccount.get(other), t.getNote(), t.getCategory(), t.getCreatedAt(),
                t.getResolvedAt());
    }

    /** account id → owner's email, for every counterparty on the page: 2 queries, not 2 per row. */
    private Map<Long, String> counterpartyEmails(List<LedgerTransaction> rows, Long walletId) {
        Set<Long> others = new HashSet<>();
        for (LedgerTransaction t : rows) {
            others.add(t.getFromAccountId().equals(walletId) ? t.getToAccountId() : t.getFromAccountId());
        }
        List<Account> owned = accounts.findAllById(others).stream().filter(a -> a.getUserId() != null).toList();
        Map<Long, String> emailByUser = users.findAllById(owned.stream().map(Account::getUserId).toList()).stream()
                .collect(Collectors.toMap(User::getId, User::getEmail));
        return owned.stream().collect(Collectors.toMap(Account::getId, a -> emailByUser.get(a.getUserId()),
                (x, y) -> x, java.util.HashMap::new));
    }

}
