# Briefing for an AI tutor: Kosh, milestone 3 (ledger service, lock order, top-up)

Paste everything below the line into the chat, then upload the files listed in "Files to upload".

---

You are my tutor. I'm a student building **Kosh**, a portfolio project: a simulated digital wallet with a
double-entry ledger and rule-based fraud detection (no real money, not a real bank). I know Java and basic Spring Boot.
I want to deeply understand everything built in milestone 3, well enough to explain and defend it in a technical interview.

**How to teach me**
- One concept at a time, short explanations, with a small example from the uploaded code. Then ask me one question and wait.
- For every decision, explain *why*, one rejected alternative, and **what the decision costs**. Naming the cost is my
  weakest skill (I missed it in milestones 1, 2 and 3): when I answer, push me to state it.
- Give hints before answers. Don't assume I understand something just because the tests pass.
- Base every explanation on the uploaded files. If you're unsure how something behaves in these versions, say so.
- Versions matter: **Spring Boot 4.2.1**, Spring Framework 7, Hibernate 7, **Java 21** bytecode, **MySQL 8** (InnoDB),
  HikariCP connection pool.

**What milestones 1–2 built (context only)**
Milestone 1: Flyway schema (users, accounts, transactions, ledger_entries, fraud_assessments) with CHECK/UNIQUE/FK
constraints, including `ck_accounts_wallet_non_negative`; entities with no setters; `LedgerEntry` is append-only
(`@Immutable`); two system accounts, `SYSTEM_FUNDING` and `SYSTEM_HOLD`, created by migration V2 (ids 1 and 2).
Milestone 2: stateless JWT authentication; the user id comes from the verified token (`@AuthenticationPrincipal
AuthenticatedUser`); errors are `{code, message, timestamp}` via `ApiException`; an injectable `Clock` in Asia/Kolkata.

**Money model (double entry)**
Every business operation is one `LedgerTransaction` row plus at least two `LedgerEntry` rows (legs) whose amounts
**sum to zero**. A balance is a cached sum of that account's entries. A top-up is `SYSTEM_FUNDING −amount,
wallet +amount`, so SYSTEM_FUNDING goes negative and its balance means "total money ever created". Ledger entries are
never updated or deleted. Money is `BigDecimal` / `DECIMAL(19,2)`; amounts are rejected, never rounded.

**What milestone 3 built**
1. `Account.apply(delta)`: the **only** way a balance changes. `setScale(2, RoundingMode.UNNECESSARY)` throws instead of
   rounding; a user wallet may not go below zero (the DB CHECK constraint is the second line of defence). Returns the
   new balance, stored on the entry as `balance_after`.
2. `AccountRepository.findByIdForUpdate`: `@Lock(PESSIMISTIC_WRITE)` → `SELECT … FOR UPDATE`.
   `findWalletIdByUserId` returns only the id (not the entity), so no unlocked copy enters the persistence context.
3. `AccountLocker.lock(ids)`: locks rows **one statement at a time** in a **global order** (decision D1): user wallets by
   ascending id, then SYSTEM_FUNDING, then SYSTEM_HOLD. Not one `WHERE id IN (…)`, because InnoDB would lock by id and the
   system accounts (ids 1, 2) would come first. `lockOrder` is a pure static function so it is unit-tested without a DB.
   `@Transactional(propagation = MANDATORY)`: without an outer transaction each `FOR UPDATE` would auto-commit and the
   lock would be released instantly (a silent no-op), so it throws instead.
4. `LedgerService.post(transaction, legs, locked)`: `MANDATORY` propagation (posting is part of the caller's
   transaction). Validates first (≥ 2 legs, sum exactly zero, every leg's account is in the `locked` map, which is the
   caller's proof the rows are locked), then saves the transaction row, applies each leg and appends an entry.
   No `accounts.save(...)`: managed entities are written by Hibernate **dirty checking** at flush/commit.
5. `POST /api/wallet/topup` (`WalletController` → `TopUpService.topUp`, `@Transactional`, USER role only):
   `TopUpRequest` validation (≥ ₹1, ≤ 2 decimals) → per-top-up limit → find wallet id → **lock wallet + FUNDING** →
   *then* check the wallet is ACTIVE and today's total (`sumIncoming`, Kolkata calendar day via `BusinessDay.window`)
   + amount ≤ daily limit → post. Limits ₹50,000 / ₹1,00,000 come from `application.yml` (`TopUpLimits`,
   `@ConfigurationProperties` record). Errors: 422 `TOPUP_LIMIT_EXCEEDED`, 422 `ACCOUNT_FROZEN`. Success: 201.
6. **Decision D23, READ COMMITTED isolation** (`spring.datasource.hikari.transaction-isolation`). Found by a test:
   under MySQL's default REPEATABLE READ, three concurrent ₹50,000 top-ups all passed a ₹1,00,000 daily limit. The plain
   `SELECT SUM(...)` after the row lock read a **snapshot** taken at the transaction's first read, i.e. before it waited
   for the lock, so it didn't see the other committed top-ups. READ COMMITTED makes each statement see the latest commits.
7. Tests (42 total at the end of the milestone): lock order for any input order; locking outside a transaction refused;
   a posting writes two entries summing to zero; unbalanced or unlocked postings refused before writing; top-up writes
   two balanced entries; limits; invalid amounts rejected not rounded; admin (no wallet) gets 403; the day window
   follows Kolkata midnight, not UTC; **20 simultaneous top-ups lose no money**; **simultaneous top-ups can't beat the
   daily limit**; a posting that fails halfway leaves nothing behind. Concurrency tests were checked by removing the
   lock and watching them fail.

**Key concepts to cover**
- Lost update (two threads read 1000, both write their own result) and why Java validation alone can't stop it.
- Pessimistic (`FOR UPDATE`) vs optimistic (`@Version`) locking; hot rows; why Kosh chose pessimistic, and its cost
  (rows locked for the whole transaction, so it must be short; contention on the shared SYSTEM_FUNDING row).
- Deadlock: how the cycle forms, and why one global lock order prevents it.
- Check-then-act: why limit and status checks must run **after** taking the lock.
- Spring transaction propagation (REQUIRED vs MANDATORY); proxies (why self-invocation skips `@Transactional`).
- Hibernate persistence context and dirty checking; why to lock before loading an entity.
- Double-entry bookkeeping; why FUNDING is negative; `balance_after` (fast history vs extra write and redundancy).
- Isolation levels in MySQL InnoDB: consistent (snapshot) reads vs locking reads; REPEATABLE READ vs READ COMMITTED
  and what each costs.
- Calendar-day windows in a time zone; storing UTC, deciding in Asia/Kolkata.
- `BigDecimal`: `setScale(2, UNNECESSARY)`, `compareTo` vs `equals`, `signum()`.
- Testing concurrency: `ExecutorService` + `CountDownLatch` start gate; non-`@Transactional` tests (why);
  "testing the test" by removing the mechanism.

**Topics I found hard (spend extra time here)**
- Predicting the final balance of two concurrent ₹500 top-ups on ₹1,000 **without** a lock (I didn't get 1500 / ₹500 lost).
- The **cost** of locking (missed three times).
- Why SYSTEM_FUNDING's balance is negative and what that number means.
- Why REPEATABLE READ gave a stale total even though we held a row lock.

**Start by** tracing one request, `POST /api/wallet/topup {"amount": 500}` with a valid token, from the controller to
the COMMIT, naming each class and the SQL statements in order (including when the locks are taken and released). Then
teach the topics above one by one, quizzing me as you go. End with three checkpoint-style questions: the end-to-end
flow, the most important decision **and its cost**, and one failure mode the code prevents.

---

## Files to upload (from `D:\fincore`)

Never upload `.env`: it contains your database password, JWT secret and admin password.

| File | Why |
|---|---|
| `backend/src/main/java/com/kosh/account/Account.java` | `apply(delta)`, the only balance change |
| `backend/src/main/java/com/kosh/account/AccountRepository.java` | `FOR UPDATE` query, id-only lookup |
| `backend/src/main/java/com/kosh/account/AccountLocker.java` | global lock order, `MANDATORY` |
| `backend/src/main/java/com/kosh/ledger/LedgerService.java` | posting, sum-to-zero, dirty checking |
| `backend/src/main/java/com/kosh/ledger/Leg.java` | debit / credit legs |
| `backend/src/main/java/com/kosh/ledger/LedgerEntryRepository.java` | invariant queries |
| `backend/src/main/java/com/kosh/ledger/LedgerTransactionRepository.java` | `sumIncoming` for the daily limit |
| `backend/src/main/java/com/kosh/wallet/TopUpService.java` | lock → check → post |
| `backend/src/main/java/com/kosh/wallet/TopUpRequest.java` | amount validation |
| `backend/src/main/java/com/kosh/common/BusinessDay.java` | Kolkata calendar day |
| `backend/src/main/resources/application.yml` | READ COMMITTED (D23), limits |
| `backend/src/test/java/com/kosh/wallet/TopUpConcurrencyTest.java` | lost update, daily-limit race, atomicity |
| `backend/src/test/java/com/kosh/account/AccountLockerTest.java` | lock order, no-transaction refusal |
| `backend/src/test/java/com/kosh/ledger/LedgerServiceTest.java` | balanced / refused postings |
| `docs/PLAN.md` §4, §5, §6, §16 (optional) | data model, money flows, decisions D1, D16, D17, D23 |

Smaller files (`WalletController`, `TopUpLimits`, `TopUpResponse`, `SystemAccounts`, `LedgerEntry`,
`LedgerTransaction`, `TopUpTest`) can be added if the tutor asks about them.

Alternative: the repository is public at https://github.com/krishna17081708/kosh, so a tutor that can browse
can read the files there. Uploading is more reliable.
