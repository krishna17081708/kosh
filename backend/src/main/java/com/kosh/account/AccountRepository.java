package com.kosh.account;

import jakarta.persistence.LockModeType;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.Collection;
import java.util.List;
import java.util.Optional;

/**
 * Spring Data generates the implementation at startup. findByType is a "derived query":
 * the method name is parsed into  SELECT a FROM Account a WHERE a.type = ?1
 */
public interface AccountRepository extends JpaRepository<Account, Long> {

    List<Account> findByType(AccountType type);

    Optional<Account> findByUserId(Long userId);

    /** Wallets of a page of users, in one query instead of one per user (the "N+1 queries" problem). */
    List<Account> findByUserIdIn(Collection<Long> userIds);

    /**
     * Only the id, not the entity: money code must not load an Account before AccountLocker locks it,
     * or the persistence context could hand back that unlocked (possibly stale) copy.
     */
    @Query("select a.id from Account a where a.userId = :userId")
    Optional<Long> findWalletIdByUserId(@Param("userId") Long userId);

    /**
     * SELECT ... FOR UPDATE: takes an exclusive row lock that is held until the surrounding transaction ends.
     * Another transaction locking the same row waits here. Only AccountLocker should call this.
     */
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select a from Account a where a.id = :id")
    Optional<Account> findByIdForUpdate(@Param("id") Long id);
}
