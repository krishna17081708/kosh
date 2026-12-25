package com.kosh.account;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

import java.time.Instant;

/**
 * One admin freeze or unfreeze: which wallet, from what to what, by whom, when. Append-only like ledger entries:
 * every column is updatable = false and there are no setters, so Hibernate can only INSERT these rows.
 */
@Entity
@Table(name = "account_status_changes")
public class AccountStatusChange {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "account_id", nullable = false, updatable = false)
    private Long accountId;

    @Enumerated(EnumType.STRING)
    @Column(name = "old_status", nullable = false, length = 20, updatable = false)
    private AccountStatus oldStatus;

    @Enumerated(EnumType.STRING)
    @Column(name = "new_status", nullable = false, length = 20, updatable = false)
    private AccountStatus newStatus;

    @Column(name = "changed_by", nullable = false, updatable = false)
    private Long changedBy;

    @Column(name = "changed_at", nullable = false, updatable = false)
    private Instant changedAt;

    protected AccountStatusChange() {
    }

    public AccountStatusChange(Long accountId, AccountStatus oldStatus, AccountStatus newStatus, Long changedBy,
                               Instant changedAt) {
        this.accountId = accountId;
        this.oldStatus = oldStatus;
        this.newStatus = newStatus;
        this.changedBy = changedBy;
        this.changedAt = changedAt;
    }

    public Long getId() { return id; }
    public Long getAccountId() { return accountId; }
    public AccountStatus getOldStatus() { return oldStatus; }
    public AccountStatus getNewStatus() { return newStatus; }
    public Long getChangedBy() { return changedBy; }
    public Instant getChangedAt() { return changedAt; }
}
