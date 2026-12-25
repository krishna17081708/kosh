package com.kosh.admin;

import com.kosh.account.Account;
import com.kosh.account.AccountRepository;
import com.kosh.account.AccountStatus;
import com.kosh.common.PageResponse;
import com.kosh.user.Role;
import com.kosh.user.User;
import com.kosh.user.UserRepository;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Sort;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.Map;
import java.util.function.Function;
import java.util.stream.Collectors;

@Service
public class AdminUserService {

    private static final int MAX_PAGE_SIZE = 100; // a client can't ask for the whole table in one request

    private final UserRepository users;
    private final AccountRepository accounts;

    public AdminUserService(UserRepository users, AccountRepository accounts) {
        this.users = users;
        this.accounts = accounts;
    }

    /**
     * Newest first, by id: AUTO_INCREMENT ids only grow, so id order is insert order, and it is the primary key
     * (no extra index needed to sort). Two queries per page (users, then their wallets), whatever the page size.
     */
    @Transactional(readOnly = true)
    public PageResponse<AdminUserView> list(int page, int size) {
        Page<User> found = users.findAll(PageRequest.of(Math.max(page, 0), Math.clamp(size, 1, MAX_PAGE_SIZE),
                Sort.by(Sort.Direction.DESC, "id")));
        Map<Long, Account> wallets = accounts.findByUserIdIn(found.map(User::getId).toList()).stream()
                .collect(Collectors.toMap(Account::getUserId, Function.identity()));
        return PageResponse.of(found, u -> AdminUserView.of(u, wallets.get(u.getId())));
    }

    /** No password hash, ever. wallet* fields are null for admins (D15). */
    public record AdminUserView(Long id, String fullName, String email, Role role, Instant createdAt,
                                Long walletId, BigDecimal balance, AccountStatus walletStatus) {
        static AdminUserView of(User u, Account wallet) {
            return new AdminUserView(u.getId(), u.getFullName(), u.getEmail(), u.getRole(), u.getCreatedAt(),
                    wallet == null ? null : wallet.getId(),
                    wallet == null ? null : wallet.getBalance(),
                    wallet == null ? null : wallet.getStatus());
        }
    }
}
