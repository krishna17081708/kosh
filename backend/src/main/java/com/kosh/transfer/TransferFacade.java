package com.kosh.transfer;

import org.springframework.dao.CannotAcquireLockException;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.stereotype.Service;

import java.sql.SQLException;

/**
 * The layer AROUND one transfer attempt (PLAN §6, D6). Deliberately NOT @Transactional:
 *
 * When a duplicate key or a deadlock happens inside TransferService.execute, that transaction is finished:
 * JPA marks it rollback-only and Hibernate's session is no longer trustworthy. Nothing can be "caught and
 * continued" inside it. So recovery happens out here, after it has rolled back, in a NEW transaction.
 */
@Service
public class TransferFacade {

    private static final int MYSQL_DEADLOCK = 1213;

    private final TransferService transferService;

    public TransferFacade(TransferService transferService) {
        this.transferService = transferService;
    }

    public TransferResponse transfer(Long userId, String idempotencyKey, TransferRequest request) {
        try {
            return attemptWithDeadlockRetry(userId, idempotencyKey, request);
        } catch (DataIntegrityViolationException e) {
            // Two requests with the same key raced: both missed the lookup, the other one committed first, and
            // our INSERT hit UNIQUE (initiator_user_id, idempotency_key). Our attempt rolled back (no money
            // moved). Load the winner in a new read-only transaction and answer exactly like a replay (D7).
            // Not found → the violation was something else; don't hide it.
            return transferService.replayExisting(userId, idempotencyKey, request).orElseThrow(() -> e);
        }
    }

    /** One retry on deadlock only (D2): defence in depth; the global lock order (D1) is the real prevention. */
    private TransferResponse attemptWithDeadlockRetry(Long userId, String key, TransferRequest request) {
        try {
            return transferService.execute(userId, key, request);
        } catch (CannotAcquireLockException e) {
            if (!isDeadlock(e)) {
                throw e; // e.g. lock wait timeout: retrying would just wait again
            }
            return transferService.execute(userId, key, request);
        }
    }

    /** MySQL reports a deadlock as SQL error 1213 somewhere in the cause chain. */
    static boolean isDeadlock(Throwable error) {
        for (Throwable t = error; t != null; t = t.getCause()) {
            if (t instanceof SQLException sql && sql.getErrorCode() == MYSQL_DEADLOCK) {
                return true;
            }
        }
        return false;
    }
}
