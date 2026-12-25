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
import java.math.RoundingMode;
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

    /**
     * The ONLY way a balance changes. Must be called by LedgerService together with a LedgerEntry for the
     * same delta, on a row locked with SELECT ... FOR UPDATE. Returns the new balance (stored as balance_after).
     * Public only because LedgerService lives in another package; nothing else should call it.
     */
    public BigDecimal apply(BigDecimal delta) {
        // setScale(2, UNNECESSARY) throws if rounding would be needed: money is rejected, never rounded (D16).
        BigDecimal next = balance.add(delta).setScale(2, RoundingMode.UNNECESSARY);
        if (type == AccountType.USER_WALLET && next.signum() < 0) {
            // Last line of defence in Java; the CHECK constraint ck_accounts_wallet_non_negative is the one in MySQL.
            throw new IllegalStateException("Wallet " + id + " cannot go negative");
        }
        this.balance = next;
        return next;
    }

    /**
     * Freezing stops money LEAVING (transfers, top-ups) and ARRIVING (new transfers, hold approvals), but never
     * stops a refund back to its owner (D13). Only user wallets: freezing SYSTEM_FUNDING would stop every top-up.
     * Idempotent: freezing a frozen wallet changes nothing, so a retried admin click is harmless.
     * Must be called on a row locked FOR UPDATE, like apply(): a transfer that already holds the lock finishes
     * first, and every later transfer sees the new status.
     */
    public void setFrozen(boolean frozen) {
        if (type != AccountType.USER_WALLET) {
            throw new IllegalStateException("Only user wallets can be frozen, not " + type);
        }
        this.status = frozen ? AccountStatus.FROZEN : AccountStatus.ACTIVE;
    }

    public Long getId() { return id; }
    public Long getUserId() { return userId; }
    public AccountType getType() { return type; }
    public BigDecimal getBalance() { return balance; }
    public AccountStatus getStatus() { return status; }
    public Instant getCreatedAt() { return createdAt; }
}
