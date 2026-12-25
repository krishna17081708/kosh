package com.kosh.account;

import com.kosh.common.ApiException;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;

/** Admin actions on accounts (PLAN §9: freeze / unfreeze). */
@Service
public class AccountAdminService {

    private final AccountRepository accounts;
    private final AccountLocker locker;

    public AccountAdminService(AccountRepository accounts, AccountLocker locker) {
        this.accounts = accounts;
        this.locker = locker;
    }

    /**
     * Locks the wallet row like any money operation does, so freezing is serialised with transfers on that wallet:
     * a transfer already running finishes with the old status; every transfer after this commit sees FROZEN.
     * Without the lock, the status write would still wait for the row at commit, but our existence/type checks
     * would read a row that might change under us.
     */
    @Transactional
    public AccountStatusResponse setFrozen(Long accountId, boolean frozen) {
        if (!accounts.existsById(accountId)) {
            throw new ApiException("ACCOUNT_NOT_FOUND", HttpStatus.NOT_FOUND, "No such account");
        }
        Account account = locker.lock(List.of(accountId)).get(accountId);
        if (account.getType() != AccountType.USER_WALLET) {
            throw new ApiException("NOT_A_USER_WALLET", HttpStatus.UNPROCESSABLE_CONTENT,
                    "Only user wallets can be frozen");
        }
        account.setFrozen(frozen);  // dirty checking writes it at commit
        return new AccountStatusResponse(account.getId(), account.getUserId(), account.getStatus());
    }

    public record AccountStatusResponse(Long accountId, Long userId, AccountStatus status) {
    }
}
