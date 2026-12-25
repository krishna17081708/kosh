package com.kosh.admin;

import com.kosh.account.Account;
import com.kosh.account.AccountRepository;
import com.kosh.user.User;
import com.kosh.user.UserRepository;
import org.springframework.stereotype.Component;

import java.util.Collection;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Function;
import java.util.stream.Collectors;

/**
 * Account id → something an admin can read: the owner's email for a wallet, the type name (SYSTEM_FUNDING,
 * SYSTEM_HOLD) for a system account. Two queries for any number of ids, so a page of 100 rows is not 200 queries.
 */
@Component
class AccountLabels {

    private final AccountRepository accounts;
    private final UserRepository users;

    AccountLabels(AccountRepository accounts, UserRepository users) {
        this.accounts = accounts;
        this.users = users;
    }

    Map<Long, String> of(Collection<Long> accountIds) {
        List<Account> found = accounts.findAllById(accountIds);
        Map<Long, String> emailByUser = users.findAllById(
                        found.stream().map(Account::getUserId).filter(id -> id != null).toList()).stream()
                .collect(Collectors.toMap(User::getId, User::getEmail));
        Map<Long, String> labels = new HashMap<>();
        for (Account a : found) {
            labels.put(a.getId(), a.getUserId() == null ? a.getType().name() : emailByUser.get(a.getUserId()));
        }
        return labels;
    }

    static <T> List<Long> accountIdsOf(List<T> rows, Function<T, Long> from, Function<T, Long> to) {
        return rows.stream().flatMap(r -> java.util.stream.Stream.of(from.apply(r), to.apply(r))).distinct().toList();
    }
}
