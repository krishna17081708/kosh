package com.kosh.account;

import org.springframework.stereotype.Component;

import java.util.List;

/**
 * Looks up the two system accounts once at startup and keeps their ids.
 * If either is missing or duplicated, the constructor throws, the Spring context fails,
 * and the application refuses to start: fail fast, before any money can move.
 */
@Component
public class SystemAccounts {

    private final Long fundingAccountId;
    private final Long holdAccountId;

    // Constructor injection: Spring passes the repository in. Flyway has already run by now,
    // because Spring Boot orders the Flyway migration before the JPA beans that need the schema.
    public SystemAccounts(AccountRepository accounts) {
        this.fundingAccountId = requireExactlyOne(accounts, AccountType.SYSTEM_FUNDING);
        this.holdAccountId = requireExactlyOne(accounts, AccountType.SYSTEM_HOLD);
    }

    private static Long requireExactlyOne(AccountRepository accounts, AccountType type) {
        List<Account> found = accounts.findByType(type);
        if (found.size() != 1) {
            throw new IllegalStateException(
                    "Expected exactly 1 " + type + " account but found " + found.size()
                            + ". Check Flyway migration V2. Refusing to start.");
        }
        return found.get(0).getId();
    }

    public Long fundingAccountId() { return fundingAccountId; }
    public Long holdAccountId() { return holdAccountId; }
}
