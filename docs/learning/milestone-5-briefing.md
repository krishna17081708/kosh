# Briefing for an AI tutor: Kosh, milestone 5 (fraud engine, holds, approve/reject)

Paste everything below the line into the chat, then upload the files listed in "Files to upload".

---

You are my tutor. I'm a student building **Kosh**, a portfolio project: a simulated digital wallet with a
double-entry ledger and rule-based fraud detection (no real money, not a real bank). I know Java and basic Spring Boot.
I want to deeply understand everything built in milestone 5, well enough to explain and defend it in a technical interview.

**How to teach me**
- One concept at a time, short explanations, with a small example from the uploaded code. Then ask me one question and wait.
- For every decision, explain *why*, one rejected alternative, and **what the decision costs**. Naming the cost is my
  weakest skill (missed in every milestone so far): when I answer, push me to state it.
- Give hints before answers. Don't assume I understand something just because the tests pass.
- Base every explanation on the uploaded files. If you're unsure how something behaves in these versions, say so.
- Versions matter: **Spring Boot 4.2.1**, Spring Framework 7, Hibernate 7, **Java 21** bytecode, **MySQL 8** (InnoDB;
  tests use MySQL 8.4 in Docker via Testcontainers).

**What milestones 1–4 built (context only)**
- Double-entry ledger: each operation is one `LedgerTransaction` row + legs (`LedgerEntry`) that sum to zero; entries
  are append-only; money is `BigDecimal` / `DECIMAL(19,2)`, rejected never rounded. Two system accounts:
  `SYSTEM_FUNDING` (source of top-ups) and `SYSTEM_HOLD` (money in held transfers).
- Stateless JWT auth; the user id always comes from the verified token. `/api/admin/**` needs role ADMIN.
- `AccountLocker.lock(ids)` takes `SELECT … FOR UPDATE` row locks in a **global order**: user wallets by ascending id,
  then SYSTEM_FUNDING, then SYSTEM_HOLD (decision D1). **READ COMMITTED** isolation (D23): a plain read after waiting
  for a lock sees the latest commits.
- Transfers: `TransferController` → `TransferFacade` (no transaction; replays on a duplicate idempotency key, retries
  once on MySQL deadlock 1213) → `TransferService.execute` (`@Transactional`, one attempt). Required `Idempotency-Key`
  header + SHA-256 request fingerprint; a replay returns the original result (D7); a reused key with a different
  request → 422. Business-rule failures (balance, limits, frozen) throw, roll back and are **not stored** (D8).
- Top-up has an Idempotency-Key too; its lookup runs *after* the wallet lock, so same-key requests queue instead of
  racing.

**What milestone 5 built**
1. **Rules as pure functions.** `FraudContext` (record): amount, `now` (ZonedDateTime in Asia/Kolkata), sender
   balance, sender wallet creation time, completed-transfer count and total, attempts in the last 10 minutes,
   distinct recipients in the last hour (including this one), and whether a COMPLETED transfer to this recipient exists.
   `FraudRule` interface: `name()` + `Optional<String> evaluate(context)` (detail for admins only). The 7 rules
   (`FraudRules`, static nested `@Component` classes):

   | Rule | Fires when | Points |
   |---|---|---|
   | LARGE_AMOUNT | amount > 5 × average completed transfer (needs ≥ 3; otherwise > ₹20,000) | 35 |
   | HIGH_VELOCITY | > 5 stored attempts in the last 10 minutes | 30 |
   | NEW_RECIPIENT_LARGE | no COMPLETED transfer to this recipient before AND amount > ₹10,000 | 25 |
   | NEW_ACCOUNT | sender wallet < 24 h old AND amount > ₹5,000 | 20 |
   | ODD_HOURS | 01:00–05:00 Asia/Kolkata | 10 |
   | FAN_OUT | ≥ 5 distinct recipients in the last hour, this one included | 30 |
   | BALANCE_DRAIN | amount > 90 % of balance AND amount > ₹1,000 | 15 |

   Comparisons **multiply instead of dividing** (`amount × count > 5 × total`, `amount × 10 > balance × 9`), so no
   rounding can flip a decision at the boundary.
2. **`FraudEngine`**: Spring injects every `FraudRule` bean as a `List` (open/closed: a new rule needs no engine
   change). Points come from config (`kosh.fraud.points`, keys written `"[LARGE_AMOUNT]"` so Spring keeps the
   underscore); score = sum of fired rules; **0–39 ALLOW, 40–69 REVIEW, 70+ BLOCK** (`review-at`, `block-at`).
   It refuses to start if the configured points and the rule beans don't match exactly (fail fast instead of a rule
   silently scoring 0).
3. **`FraudContextBuilder`** encodes the **counting table (D9)**: every stored attempt (COMPLETED, PENDING_REVIEW,
   BLOCKED, REJECTED) counts toward velocity and fan-out; only COMPLETED counts toward the average and "known
   recipient", so large blocked attempts can't raise the average. It runs **after** the wallets are locked, so
   parallel transfers from one sender are evaluated one at a time and each sees the ones before it.
4. **Wired into `TransferService.execute`** after the business checks:
   - ALLOW → post sender −X, receiver +X → status COMPLETED → **201**.
   - REVIEW → lock SYSTEM_HOLD now (last in D1) → post sender −X, HOLD +X → status PENDING_REVIEW → **202**.
     The transaction row still records the intended receiver (`to_account_id`).
   - BLOCK → save the row with status BLOCKED and **no ledger entries**; this is a normal return, *not* an exception,
     so it commits and feeds the sender's history → **422** `TransferBlockedResponse {code: TRANSFER_BLOCKED,
     generic message, reference, timestamp}`. No rule names or score are shown to users (D18).
   - A `FraudAssessment` (score, decision, triggered rules as JSON) is stored for every decision.
   - Replays return the **original** outcome, read from the assessment's decision (D7), even if an admin has since
     approved or rejected the hold. `createdAt` is truncated to microseconds because MySQL `DATETIME(6)` rounds extra
     digits, and a replay must equal the original response.
   - `TransferController` returns `ResponseEntity<?>` because the HTTP status is decided at runtime.
5. **`HoldReviewService.resolve(reference, outcome, reviewerType, reviewerId)`** (`@Transactional`):
   lock the original transaction row (`findByReferenceForUpdate`, `PESSIMISTIC_WRITE`) → must be a PENDING_REVIEW
   transfer, else **409 ALREADY_RESOLVED** (D3) → lock the one wallet involved, then SYSTEM_HOLD (D1) → approve needs an
   ACTIVE receiver, else **422 RECEIVER_NOT_ACTIVE** (D13); reject is always allowed → post a **new** transaction
   (`HOLD_RELEASE`: HOLD −X, receiver +X, or `HOLD_REFUND`: HOLD −X, sender +X) linked by `related_transaction_id` →
   original moves forward to COMPLETED or REJECTED with `resolved_at` → the assessment records outcome, reviewer type and
   reviewer id. Supports `EXPIRED` for the milestone 6 expiry job.
6. **`AdminFraudController`**: `POST /api/admin/fraud/{reference}/approve` and `/reject`; reviewer id from the token.
   No Idempotency-Key: a retried resolve simply gets 409 and moves no money.
7. **Tests** (74 total at the end of the milestone):
   - `FraudRulesTest`: every rule just below and just above its boundary; ODD_HOURS computed in Kolkata, not UTC.
   - `FraudEngineTest`: score sum, inclusive thresholds, startup validation, a realistic cash-out scoring 75 → BLOCK.
   - `FraudFlowTest`: ALLOW 201 score 0; REVIEW 202 (money in HOLD, receiver 0, identical replay); BLOCK 422 (stored,
     no entries, no rule details in the body, identical replay); the counting table.
   - `HoldReviewTest`: approve pays once and records the reviewer; reject refunds; second resolve 409; USER 403;
     unknown 404; a never-held transfer 409.
   - `HoldConcurrencyTest`: two parallel approves → exactly one wins; approve vs reject → money exists once; 5 approvals
     + 5 new holds to the same recipient in parallel → all succeed.
   - Test setup: a **noon Kolkata test clock** (`@Primary Clock` in `TestcontainersConfig`), otherwise ODD_HOURS would
     make night runs flaky; `TransferTest` runs with fraud thresholds out of reach so it tests business rules only.
   - Verified by removing each mechanism: counting test fails if the average counts every attempt (3 vs 6); without
     the transaction-row lock both parallel approves succeed (double release); with approve locking HOLD before the
     wallet, 3 of 3 runs failed with 10 MySQL deadlocks each, despite the one deadlock retry.

**Key concepts to cover**
- Rule engines: pure functions, open/closed principle, injecting `List<Interface>` in Spring, config vs constants.
- Fail-fast configuration validation; `@ConfigurationProperties` records; map-key binding with `[...]`.
- Why multiplying beats dividing for money comparisons.
- Reading history after the lock (and what a pre-lock read would let a fraudster do); the cost of queries inside a
  locked transaction.
- The counting table: which statuses count for what, and the attack it prevents.
- Why BLOCK is a stored, committed result while business failures roll back; rejected alternative: throw + save in a
  `REQUIRES_NEW` transaction.
- Holds: reserving money in a system account; HTTP 202 semantics; why the receiver sees nothing yet (D14).
- Resolve-once with a row lock + status check vs optimistic `@Version`; forward-only status; settlement as a new linked
  transaction instead of editing the original.
- Lock ordering across features (transaction row → wallet → HOLD) and why the deadlock retry is only defence in depth.
- Idempotent replay of a non-terminal outcome (original vs current state).
- Test design: fixed/offset clocks, separate Spring contexts and their cost, "testing the test" by breaking the mechanism.

**Topics I found hard (spend extra time here)**
- The **cost** of each decision (points in config, reading history under the lock, debiting the sender at hold time,
  storing BLOCKs, a second Spring context in tests).
- Why a hold debits the sender immediately instead of moving money only on approval.
- Why the approve locks the transaction row first, and whether another order could deadlock.
- Why MySQL picked the new transfers, not the approvals, as deadlock victims in the broken-order experiment.

**Start by** tracing one ₹12,000 transfer from a one-day-old account to a new recipient: controller → facade →
service → fraud context → engine (which rules fire, score 45) → REVIEW posting → 202. Then trace an admin's approve
of that hold to the receiver's balance, naming every lock in order. Then teach the topics above one by one, quizzing me
as you go. End with three checkpoint-style questions: the end-to-end flow, the most important decision **and its
cost**, and one failure mode the code prevents.

---

## Files to upload (from `D:\fincore`)

Never upload `.env`: it contains your database password, JWT secret and admin password.

| File | Why |
|---|---|
| `backend/src/main/java/com/kosh/fraud/FraudContext.java` | what the rules may read |
| `backend/src/main/java/com/kosh/fraud/FraudRule.java` | the rule interface |
| `backend/src/main/java/com/kosh/fraud/FraudRules.java` | the 7 rules |
| `backend/src/main/java/com/kosh/fraud/FraudEngine.java` | scoring, thresholds, startup validation |
| `backend/src/main/java/com/kosh/fraud/FraudContextBuilder.java` | counting table (D9) |
| `backend/src/main/java/com/kosh/fraud/HoldReviewService.java` | approve / reject, resolve once |
| `backend/src/main/java/com/kosh/admin/AdminFraudController.java` | admin endpoints |
| `backend/src/main/java/com/kosh/transfer/TransferService.java` | ALLOW / REVIEW / BLOCK posting, replay |
| `backend/src/main/java/com/kosh/transfer/TransferController.java` | 201 / 202 / 422 |
| `backend/src/main/java/com/kosh/transfer/TransferBlockedResponse.java` | generic blocked body |
| `backend/src/main/java/com/kosh/ledger/LedgerTransactionRepository.java` | history queries, row lock |
| `backend/src/main/resources/application.yml` | `kosh.fraud` points and thresholds |
| `backend/src/test/java/com/kosh/fraud/FraudRulesTest.java` | rule boundaries |
| `backend/src/test/java/com/kosh/fraud/FraudFlowTest.java` | the three outcomes, counting table |
| `backend/src/test/java/com/kosh/fraud/HoldConcurrencyTest.java` | parallel approves, holds vs approvals |
| `docs/PLAN.md` §5, §6, §7, §16 (optional) | money flows, hold resolution, fraud design, decisions |

Smaller files (`FraudProperties`, `FraudAssessment`, `FraudAssessmentRepository`, `TriggeredRule`, `FraudEngineTest`,
`HoldReviewTest`, `TestcontainersConfig`, `AccountLocker`) can be added if the tutor asks about them.

Alternative: the repository is public at https://github.com/krishna17081708/kosh, so a tutor that can browse can read
the files there. **But milestone 5 is not pushed yet**, so GitHub doesn't have these files until you push. Upload them.
