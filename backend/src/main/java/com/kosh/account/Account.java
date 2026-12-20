package com.kosh.account;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

import java.math.BigDecimal;
import java.time.Instant;

@Entity
@Table(name = "accounts")
public class Account {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    /** Owner's id, or null for system accounts. A plain id, not a @ManyToOne User (see Step 4 notes). */
    @Column(name = "user_id", updatable = false)
    private Long userId;

    @Enumerated(EnumType.STRING)
    @Column(name = "account_type", nullable = false, length = 20, updatable = false)
    private AccountType type;

    @Column(nullable = false, precision = 19, scale = 2)
    private BigDecimal balance;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 20)
    private AccountStatus status;

    @Column(name = "created_at", nullable = false, updatable = false)
    private Instant createdAt;

    protected Account() {
    }

    private Account(Long userId, AccountType type, Instant createdAt) {
        this.userId = userId;
        this.type = type;
        this.balance = BigDecimal.ZERO.setScale(2);
        this.status = AccountStatus.ACTIVE;
        this.createdAt = createdAt;
    }

    /** Factory methods make the two legal shapes explicit (mirrors CHECK ck_accounts_owner). */
    public static Account walletFor(Long userId, Instant now) {
        if (userId == null) throw new IllegalArgumentException("A wallet needs an owner");
        return new Account(userId, AccountType.USER_WALLET, now);
    }

    public static Account system(AccountType type, Instant now) {
        if (type == AccountType.USER_WALLET) throw new IllegalArgumentException("Not a system account type");
        return new Account(null, type, now);
    }

    public Long getId() { return id; }
    public Long getUserId() { return userId; }
    public AccountType getType() { return type; }
    public BigDecimal getBalance() { return balance; }
    public AccountStatus getStatus() { return status; }
    public Instant getCreatedAt() { return createdAt; }
}
