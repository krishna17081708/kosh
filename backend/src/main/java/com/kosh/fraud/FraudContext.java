package com.kosh.fraud;

import java.math.BigDecimal;
import java.time.ZonedDateTime;

/**
 * Everything the rules may look at, gathered ONCE per transfer (after the wallets are locked, PLAN §6 step 5).
 * Rules are pure functions of this record: no repositories, no clock, so each is unit-tested with plain values.
 * Which past transfers feed which field is the counting table (D9); the builder that fills it comes next step.
 *
 * @param amount                     this transfer
 * @param now                        the business time, Asia/Kolkata (D11), from the injected Clock
 * @param senderBalance              before this transfer
 * @param senderAccountCreatedAt     when the sender's wallet was created
 * @param completedCount             sender's COMPLETED transfers, all time (D9: average uses completed only)
 * @param completedTotal             their total amount (sum, not average: rules compare without dividing)
 * @param attemptsLast10Minutes      sender's stored attempts in the last 10 min, all statuses (D9), not this one
 * @param recipientsLastHour         distinct recipients in the last hour, all statuses, INCLUDING this recipient
 * @param sentToRecipientBefore      a COMPLETED transfer to this recipient exists
 */
public record FraudContext(
        BigDecimal amount,
        ZonedDateTime now,
        BigDecimal senderBalance,
        ZonedDateTime senderAccountCreatedAt,
        long completedCount,
        BigDecimal completedTotal,
        long attemptsLast10Minutes,
        long recipientsLastHour,
        boolean sentToRecipientBefore) {
}
