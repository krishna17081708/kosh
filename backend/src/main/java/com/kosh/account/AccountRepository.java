package com.kosh.account;

import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.Optional;

/**
 * Spring Data generates the implementation at startup. findByType is a "derived query":
 * the method name is parsed into  SELECT a FROM Account a WHERE a.type = ?1
 */
public interface AccountRepository extends JpaRepository<Account, Long> {

    List<Account> findByType(AccountType type);

    Optional<Account> findByUserId(Long userId);
}
