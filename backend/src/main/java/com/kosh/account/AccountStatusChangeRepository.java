package com.kosh.account;

import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;

public interface AccountStatusChangeRepository extends JpaRepository<AccountStatusChange, Long> {

    /** Newest first. Uses INDEX (account_id, changed_at). */
    List<AccountStatusChange> findByAccountIdOrderByChangedAtDescIdDesc(Long accountId);
}
