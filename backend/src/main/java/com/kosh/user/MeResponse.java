package com.kosh.user;

import com.kosh.account.Account;
import com.kosh.account.AccountStatus;

import java.math.BigDecimal;

/** GET /api/me: profile + wallet. wallet is null for admins, who have no wallet (D15). */
public record MeResponse(Long id, String fullName, String email, Role role, Wallet wallet) {

    public record Wallet(Long accountId, BigDecimal balance, AccountStatus status) {
        static Wallet from(Account account) {
            return new Wallet(account.getId(), account.getBalance(), account.getStatus());
        }
    }

    static MeResponse of(User user, Account walletOrNull) {
        return new MeResponse(user.getId(), user.getFullName(), user.getEmail(), user.getRole(),
                walletOrNull == null ? null : Wallet.from(walletOrNull));
    }
}
