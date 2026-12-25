package com.kosh.account;

import com.kosh.common.ApiException;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Clock;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.List;

/** Admin actions on accounts (PLAN §9: freeze / unfreeze). */
@Service
public class AccountAdminService {

    private final AccountRepository accounts;
    private final AccountLocker locker;
    private final AccountStatusChangeRepository statusChanges;
    private final Clock clock;

    public AccountAdminService(AccountRepository accounts, AccountLocker locker,
                               AccountStatusChangeRepository statusChanges, Clock clock) {
        this.accounts = accounts;
        this.locker = locker;
        this.statusChanges = statusChanges;
        this.clock = clock;
    }

    /**
     * Locks the wallet row like any money operation does, so freezing is serialised with transfers on that wallet:
     * a transfer already running finishes with the old status; every transfer after this commit sees FROZEN.
     * Without the lock, the status write would still wait for the row at commit, but our existence/type checks
     * would read a row that might change under us.
     */
    @Transactional
    public AccountStatusResponse setFrozen(Long accountId, boolean frozen, Long adminId) {
        if (!accounts.existsById(accountId)) {
            throw new ApiException("ACCOUNT_NOT_FOUND", HttpStatus.NOT_FOUND, "No such account");
        }
        Account account = locker.lock(List.of(accountId)).get(accountId);
        if (account.getType() != AccountType.USER_WALLET) {
            throw new ApiException("NOT_A_USER_WALLET", HttpStatus.UNPROCESSABLE_CONTENT,
                    "Only user wallets can be frozen");
        }
        AccountStatus before = account.getStatus();
        account.setFrozen(frozen);  // dirty checking writes it at commit
        // Audit in the SAME transaction as the change: both commit or neither does, so there is never a status
        // change without its audit row (or an audit row for a change that rolled back). A repeated freeze changes
        // nothing and is not recorded: the trail lists state changes, and each row's old_status is then meaningful.
        if (account.getStatus() != before) {
            statusChanges.save(new AccountStatusChange(accountId, before, account.getStatus(), adminId,
                    clock.instant().truncatedTo(ChronoUnit.MICROS)));
        }
        return new AccountStatusResponse(account.getId(), account.getUserId(), account.getStatus());
    }

    /** The audit trail of one account, newest first (empty for an account never frozen). */
    @Transactional(readOnly = true)
    public List<StatusChangeView> history(Long accountId) {
        if (!accounts.existsById(accountId)) {
            throw new ApiException("ACCOUNT_NOT_FOUND", HttpStatus.NOT_FOUND, "No such account");
        }
        return statusChanges.findByAccountIdOrderByChangedAtDescIdDesc(accountId).stream()
                .map(c -> new StatusChangeView(c.getOldStatus(), c.getNewStatus(), c.getChangedBy(), c.getChangedAt()))
                .toList();
    }

    public record StatusChangeView(AccountStatus oldStatus, AccountStatus newStatus, Long changedBy, Instant changedAt) {
    }

    public record AccountStatusResponse(Long accountId, Long userId, AccountStatus status) {
    }
}
