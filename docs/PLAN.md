# Kosh: Project Plan

> A digital wallet and double-entry ledger with rule-based fraud detection.
> Modelled on core-banking principles. **Not** a bank: no real money, no KYC, no payment network.
> The transfer and fraud-hold design was stress-tested in a grilling session on 2026-12-19; every decision is listed in §16.

---

## 1. Goals, non-goals and features

**Goals**
- Money is never created, lost or duplicated, even under concurrent requests, retries and crashes.
- Every rupee movement is traceable through an append-only ledger.
- Suspicious transfers are scored, held or blocked, with the reasons recorded for admins.
- Everything is tested, containerised and runnable with one command.

**Non-goals (v2 ideas)**
- Real payment gateway / UPI, KYC, OTP/email verification, PDF statements, multi-currency, Redis, rate limiting,
  ML-based fraud models, any AI/LLM features.

**Features (30)**

| # | Area | Feature |
|---|---|---|
| 1 | User | Register and log in (BCrypt, JWT) |
| 2 | User | Wallet with live ₹ balance |
| 3 | User | Add money (simulated top-up, with limits) |
| 4 | User | Send money by email, with a note |
| 5 | User | Transaction history with filters and pagination |
| 6 | User | Dashboard: balance, recent activity, money in vs out chart |
| 7 | User | Spending categories (keyword rules) |
| 8 | User | Clear transfer status: Completed / On hold / Blocked |
| 9 | Safety | Double-entry ledger; entries never edited |
| 10 | Safety | Atomic (all-or-nothing) transfers |
| 11 | Safety | Concurrency-safe: row locks in a global order, deadlock retry |
| 12 | Safety | Idempotency keys with request fingerprint |
| 13 | Safety | Per-transfer, daily and top-up limits; no self-transfer |
| 14 | Safety | Clean error codes and HTTP statuses |
| 15 | Fraud | Risk score from 7 rules |
| 16 | Fraud | ALLOW / REVIEW / BLOCK decision |
| 17 | Fraud | Held-funds account for transfers under review |
| 18 | Fraud | Admin review queue: approve / reject |
| 19 | Fraud | Stored record of every fraud decision and the rules that fired |
| 20 | Fraud | Fraud stats panel |
| 21 | Fraud | Holds auto-refunded after 48 h |
| 22 | Fraud | Fraud simulation report (detection rate, false positives) |
| 23 | Admin | View all users and transactions |
| 24 | Admin | Freeze / unfreeze accounts |
| 25 | Admin | Ledger health check (4 invariants) |
| 26 | Eng | Flyway migrations |
| 27 | Eng | Unit, integration and concurrency tests |
| 28 | Eng | Docker Compose |
| 29 | Eng | GitHub Actions CI |
| 30 | Eng | README with architecture diagram and design decisions |

---

## 2. Architecture

```
┌──────────────────────┐   HTTPS + JWT   ┌──────────────────────────────────────────┐
│  React + TypeScript  │ ──────────────▶ │           Spring Boot (REST API)          │
│  (Vite, Tailwind,    │                 │                                          │
│   TanStack Query,    │ ◀────────────── │  auth ─ account ─ transfer ─ ledger       │
│   Recharts)          │      JSON       │                       │                  │
└──────────────────────┘                 │        fraud engine (7 rules) ─ category  │
                                         │                       │                  │
                                         │      admin review ─ hold-expiry job       │
                                         └───────────────┬──────────────────────────┘
                                                         │ JPA / Flyway
                                                         ▼
                                                    ┌─────────┐
                                                    │ MySQL 8 │
                                                    └─────────┘
```

A **modular monolith**: one deployable, packages split by business area. Chosen over microservices because a
transfer must update several accounts in **one database transaction**; splitting that across services would need
sagas/outbox patterns that add complexity without benefit at this scale. There are **no external network calls**
anywhere in the money path.

---

## 3. Repository layout

```
fincore/                      (repo root; project name: kosh)
├── backend/                  Spring Boot 4.2, Java 21 bytecode, Maven wrapper
│   └── src/main/java/com/kosh/
│       ├── common/           errors, ApiException, GlobalExceptionHandler, money validation
│       ├── config/           SecurityConfig, JwtAuthFilter, ClockConfig (Asia/Kolkata), CORS, seeders
│       ├── auth/             register, login, JwtService
│       ├── user/             User, Role
│       ├── account/          Account, AccountType, AccountStatus, AccountLocker (global lock order), wallet endpoints
│       ├── ledger/           LedgerTransaction, LedgerEntry, LedgerService, LedgerHealthService
│       ├── transfer/         TransferFacade (retry + duplicate handling), TransferService (@Transactional),
│       │                     RequestFingerprint, limits
│       ├── fraud/            FraudRule + 7 rules, FraudEngine, FraudContext, HoldReviewService, HoldExpiryJob
│       ├── category/         Categorizer interface, KeywordCategorizer
│       ├── dashboard/        summary endpoint for charts
│       └── admin/            admin endpoints
├── frontend/                 Vite + React + TypeScript
├── docker-compose.yml        mysql + backend + frontend
├── .github/workflows/ci.yml  build + test on every push
├── .env.example              config template (real .env is git-ignored)
├── docs/PLAN.md              this file
└── README.md
```

---

## 4. Data model

```
users
  id PK, full_name, email UNIQUE, password_hash, role (USER|ADMIN), created_at
  -- ADMIN users have no wallet (decision D15)

accounts
  id PK, user_id FK NULL (NULL for system accounts),
  account_type (USER_WALLET | SYSTEM_FUNDING | SYSTEM_HOLD),
  balance DECIMAL(19,2), status (ACTIVE|FROZEN), created_at

transactions                          -- one row per business operation
  id PK, reference VARCHAR(40) UNIQUE,  -- public id shown to users, e.g. KSH-<uuid>
  initiator_user_id FK NULL,          -- NULL when created by the system (expiry refunds)
  idempotency_key VARCHAR(64) NULL,
  request_fingerprint CHAR(64) NULL,  -- SHA-256 of recipient + amount + note (D5)
  type (TOPUP | TRANSFER | HOLD_RELEASE | HOLD_REFUND),
  status (COMPLETED | PENDING_REVIEW | BLOCKED | REJECTED),
  amount DECIMAL(19,2), from_account_id, to_account_id,
  note, category, related_transaction_id, created_at, resolved_at NULL
  UNIQUE (initiator_user_id, idempotency_key)
  INDEX (from_account_id, created_at), INDEX (status, created_at)

ledger_entries                        -- append-only; never UPDATEd or DELETEd
  id PK, transaction_id FK, account_id FK,
  amount DECIMAL(19,2)  -- signed: negative = debit, positive = credit
  balance_after DECIMAL(19,2), created_at
  INDEX (account_id, created_at)

fraud_assessments
  id PK, transaction_id FK UNIQUE, score, decision (ALLOW|REVIEW|BLOCK),
  triggered_rules JSON  -- e.g. [{"rule":"LARGE_AMOUNT","points":35,"detail":"₹40,000 vs avg ₹800"}]
  review_outcome (APPROVED|REJECTED|EXPIRED) NULL,
  reviewed_by_type (ADMIN|SYSTEM) NULL, reviewed_by FK NULL, reviewed_at NULL, created_at
```

Only transfers that reach the fraud engine create rows. Business-rule failures (insufficient balance, limits,
frozen account, validation) are **not stored** (D8).

**Invariants**: checked by the ledger health check (D21):
1. The sum of all ledger entries is 0 (and each transaction's entries sum to 0).
2. Each account's `balance` equals the sum of its entries.
3. `SYSTEM_HOLD.balance` equals the sum of `amount` over transactions in `PENDING_REVIEW`.
4. No transaction has been `PENDING_REVIEW` for longer than 48 h + one expiry-job interval.

**Money:** `BigDecimal` in Java, `DECIMAL(19,2)` in MySQL. Never `double`/`float`.

### System accounts
| Account | Purpose |
|---|---|
| `SYSTEM_FUNDING` | Source of simulated top-ups. Goes negative by the total money ever added; that is correct. |
| `SYSTEM_HOLD` | Holds money for transfers under fraud review. Balance = total currently held. |

---

## 5. Money flows (all double-entry)

| Operation | Ledger entries | Resulting status |
|---|---|---|
| Top-up ₹1000 | FUNDING −1000, user +1000 | COMPLETED |
| Transfer, ALLOW | sender −X, receiver +X | COMPLETED |
| Transfer, REVIEW | sender −X, HOLD +X | PENDING_REVIEW |
| Admin approves | new HOLD_RELEASE tx: HOLD −X, receiver +X | original → COMPLETED |
| Admin rejects | new HOLD_REFUND tx: HOLD −X, sender +X | original → REJECTED |
| Hold expires (48 h) | new HOLD_REFUND tx: HOLD −X, sender +X (by SYSTEM) | original → REJECTED (outcome EXPIRED) |
| Transfer, BLOCK | *no entries* (no money moves) | BLOCKED |

---

## 6. The transfer algorithm (core of the project)

### Two layers (D6)

Inside a `@Transactional` method, a duplicate-key error or a deadlock marks the transaction **rollback-only**:
it cannot be caught and continued in the same transaction. So retry and duplicate handling sit *outside* it.

```
TransferFacade.transfer(...)                         ← NO transaction
  categorise note (KeywordCategorizer)
  try   TransferService.execute(...)                 ← @Transactional, one attempt
  catch duplicate key on (user, idempotency_key)     → load existing row in a NEW transaction → replay (D7)
  catch deadlock (MySQL 1213)                        → call execute(...) once more (D2)
```

### One attempt: `TransferService.execute` (`@Transactional`)

```
1. Look up (user, idempotencyKey).
   - exists, same fingerprint      → return the stored result (same HTTP status and body)       [D4, D7]
   - exists, different fingerprint → 422 IDEMPOTENCY_KEY_REUSED                                  [D5]
2. Validate: amount ≥ ₹1, ≤ 2 decimals (reject, never round), ≤ per-transfer limit;            [D16]
   recipient exists ("No Kosh user with this email" if not); recipient is not self.
3. Lock accounts in the GLOBAL ORDER: user wallets by ascending id, then system accounts.       [D1]
   For a transfer: sender + receiver wallets (sorted), and SYSTEM_HOLD last if needed.
4. Checks (failures throw, roll back, and are NOT stored):                                       [D8]
   - sender ACTIVE (else ACCOUNT_FROZEN); receiver ACTIVE and a user wallet
     (else generic RECIPIENT_UNAVAILABLE, D20)
   - sender balance ≥ amount
   - today's sent total (COMPLETED + PENDING_REVIEW, calendar day Asia/Kolkata) + amount ≤ daily limit  [D9, D10]
5. Build FraudContext from the sender's history. Read AFTER locking, so concurrent transfers
   from the same sender are serialised and see each other.
6. FraudEngine.evaluate(context) → score, decision, triggered rules.
7. Post according to the decision (§5) and save the transaction (with key and fingerprint) and the assessment.
   For REVIEW, SYSTEM_HOLD is locked now; it is last in the global order, so this keeps the order.
8. Return: 201 COMPLETED · 202 PENDING_REVIEW · 422 TRANSFER_BLOCKED (generic message + reference).  [D18, D19]
```

### Hold resolution: approve / reject / expire (`HoldReviewService`)

```
@Transactional resolve(reference, outcome, reviewer):
  1. SELECT the original transaction FOR UPDATE.
  2. If status ≠ PENDING_REVIEW → 409 ALREADY_RESOLVED.                                         [D3]
  3. Lock wallet(s) involved, then SYSTEM_HOLD (global order).                                   [D1]
  4. APPROVE: receiver must be ACTIVE (else refuse; admin may only reject).                      [D13]
     REJECT / EXPIRE: always allowed, even if the sender is frozen (money returns to its owner).
  5. Post HOLD_RELEASE or HOLD_REFUND entries (§5); update status (forward only), resolved_at,
     assessment.review_outcome, reviewed_by_type, reviewed_by.
```

`HoldExpiryJob` (`@Scheduled`, every 15 min): finds `PENDING_REVIEW` older than 48 h and calls `resolve(…, EXPIRE, SYSTEM)`
**one hold per transaction**, so one failure doesn't roll back the others and locks stay short (D12).
Because it uses the same row lock and status check, an admin and the job resolving the same hold concurrently is safe.

### Why pessimistic locking (`FOR UPDATE`) instead of optimistic (`@Version`)?
Transfers on the same wallet are expected to collide (rapid taps, retries). Optimistic locking would make many fail
and retry; pessimistic locking queues them. Trade-off: rows are locked for the whole transaction, so the transaction
must stay short. Kosh makes no network calls inside it.

### Known limitations (honest interview points)
- `SYSTEM_FUNDING` and `SYSTEM_HOLD` are single shared rows: every top-up and every held transfer contends on them.
  Fine at this scale; at large scale, shard system accounts or derive their balance from entries.
- Calendar-day limits allow a burst around midnight (₹1L at 23:59 + ₹1L at 00:01). Accepted; the velocity rule covers it.
- "No Kosh user with this email" allows email enumeration. Mitigation (rate limiting) is a v2 item.

---

## 7. Fraud detection

Rule-based, explainable, deterministic. Each rule is a class implementing `FraudRule`, so new rules are added without
touching the engine (open/closed principle). Time comes from an injected `Clock` in **`Asia/Kolkata`**, never the
server's default zone (D11).

| Rule | Trigger | Points |
|---|---|---|
| `LARGE_AMOUNT` | amount > 5 × sender's average **completed** transfer (needs ≥ 3; otherwise > ₹20,000) | 35 |
| `HIGH_VELOCITY` | > 5 transfer attempts in last 10 minutes | 30 |
| `NEW_RECIPIENT_LARGE` | never sent to this recipient before AND amount > ₹10,000 | 25 |
| `NEW_ACCOUNT` | sender account < 24 h old AND amount > ₹5,000 | 20 |
| `ODD_HOURS` | 01:00–05:00 Asia/Kolkata | 10 |
| `FAN_OUT` | ≥ 5 distinct recipients in last hour (including this one) | 30 |
| `BALANCE_DRAIN` | amount > 90% of current balance AND amount > ₹1,000 | 15 |

**Decision:** score 0–39 ALLOW · 40–69 REVIEW · 70+ BLOCK. Thresholds and points live in `application.yml`.

**What counts toward what (D9)**

| Status of a past transfer | Daily limit | Velocity / fan-out | Average for `LARGE_AMOUNT` |
|---|---|---|---|
| COMPLETED | ✔ | ✔ | ✔ |
| PENDING_REVIEW | ✔ | ✔ | ✘ |
| BLOCKED | ✘ | ✔ | ✘ |
| REJECTED | ✘ | ✔ | ✘ |

Blocked attempts are excluded from the average so a fraudster cannot raise the average with large blocked attempts.

**Visibility (D14, D18)**
- Sender: "On hold for review", or for BLOCK a generic message plus reference. Rule details are never shown to users.
- Receiver: sees nothing until a hold is approved.
- Admin: score, decision and every triggered rule with points and detail.

**Evaluation:** `FraudSimulationTest` generates labelled synthetic scenarios (normal users vs. account takeover,
mule fan-out, new-account cash-out, etc.), runs the engine and prints detection rate (recall), false-positive rate and
per-rule hit counts. Limitation to state openly: synthetic data reflects the rules' own assumptions, so it validates
behaviour, not real-world effectiveness.

---

## 8. Spending categories

`KeywordCategorizer`: keyword map → FOOD, TRAVEL, BILLS, SHOPPING, RENT, OTHER. Behind a `Categorizer` interface
(dependency inversion), so another implementation could be added in v2 without touching transfer code.
Categorisation runs in the facade, before the transaction.

---

## 9. REST API

All responses JSON. Errors: `{ "code": "INSUFFICIENT_BALANCE", "message": "...", "timestamp": "..." }`.
Money-moving POSTs require header `Idempotency-Key: <uuid>`; the client creates a new UUID per new send and reuses it
only for retries of that send (D4).

| Method | Path | Role | Purpose |
|---|---|---|---|
| POST | `/api/auth/register` | public | create user + wallet |
| POST | `/api/auth/login` | public | returns JWT |
| GET | `/api/me` | user | profile + wallet |
| POST | `/api/wallet/topup` | user | simulated add money (≤ ₹50,000 each, ≤ ₹1,00,000/day) (D17) |
| POST | `/api/transfers` | user | send money |
| GET | `/api/transactions?type=&page=&size=` | user | own history (incoming holds hidden until approved) |
| GET | `/api/transactions/{reference}` | user | one own transaction |
| GET | `/api/dashboard/summary?days=30` | user | daily in/out series + category totals |
| GET | `/api/admin/users` | admin | users with wallet status |
| POST | `/api/admin/accounts/{id}/freeze` · `/unfreeze` | admin | freeze/unfreeze |
| GET | `/api/admin/transactions?status=&page=` | admin | all transactions |
| GET | `/api/admin/fraud/queue` | admin | PENDING_REVIEW with assessments |
| POST | `/api/admin/fraud/{reference}/approve` · `/reject` | admin | resolve hold |
| GET | `/api/admin/fraud/stats` | admin | allow/review/block counts, top rules |
| GET | `/api/admin/ledger/health` | admin | the 4 invariants (§4) |

**Transfer outcomes (D19)**

| Outcome | HTTP | Body |
|---|---|---|
| Completed | 201 Created | reference, status COMPLETED |
| Held for review | 202 Accepted | reference, status PENDING_REVIEW |
| Fraud blocked | 422 `TRANSFER_BLOCKED` | reference, generic message |
| Idempotent repeat | same as original | stored result |

**Error codes → HTTP**

| Code | HTTP |
|---|---|
| `VALIDATION_FAILED` (amount, scale, missing fields) | 400 |
| bad credentials / missing or invalid JWT | 401 |
| not allowed (role) | 403 |
| `USER_NOT_FOUND`, `TRANSACTION_NOT_FOUND` (also someone else's transaction, D24) | 404 |
| `ALREADY_RESOLVED` (hold) | 409 |
| `INSUFFICIENT_BALANCE`, `DAILY_LIMIT_EXCEEDED`, `TOPUP_LIMIT_EXCEEDED`, `ACCOUNT_FROZEN`, `RECIPIENT_UNAVAILABLE`, `SELF_TRANSFER`, `IDEMPOTENCY_KEY_REUSED`, `TRANSFER_BLOCKED`, `RECEIVER_NOT_ACTIVE` (approve) | 422 |

---

## 10. Security

- BCrypt password hashing; JWT (HS256) with 1-hour expiry; secret from env var, never committed.
- Role-based access: `/api/admin/**` requires ADMIN. Admins have no wallet (D15).
- Users can only read their own transactions (checked in the service, not just the UI).
- Fraud rule details visible to admins only; users get generic messages (D18). Recipient status is never revealed (D20).
- Admin account seeded on startup from `ADMIN_EMAIL` / `ADMIN_PASSWORD` env vars.
- All secrets in `.env` (git-ignored); `.env.example` documents names only.
- Bean Validation on all inputs; amounts validated server-side regardless of UI.
- Known risk: email enumeration via recipient lookup (no rate limiting in v1).

---

## 11. Frontend pages

| Page | Contents |
|---|---|
| Login / Register | forms with validation |
| Dashboard | balance card, 30-day in/out chart, category breakdown, recent 5 transactions |
| Send money | recipient email, amount, note → Completed / On hold / Blocked (generic message + reference) |
| Add money | amount → simulated top-up |
| History | table with type filter, status badges, pagination |
| Admin · Overview | fraud stats, ledger health indicator (4 invariants) |
| Admin · Fraud queue | held transfers, score, triggered rules, age, Approve / Reject |
| Admin · Users | list, freeze / unfreeze |
| Admin · Transactions | all transactions with status filter |

Each send generates a fresh `Idempotency-Key`, reused if that request is retried; the submit button is disabled while
a request is in flight. Frontend design is planned and reviewed with the `impeccable` skill (engine disabled; see CLAUDE.md).

---

## 12. Testing strategy

| Level | What | Tools |
|---|---|---|
| Unit | each of the 7 fraud rules; engine thresholds; counting table (D9); keyword categorizer; amount validation incl. 3-decimal rejection; request fingerprint | JUnit 5, Mockito, fixed `Clock` in Asia/Kolkata |
| Integration | register/login; top-up + top-up limits; transfer; insufficient balance (not stored); frozen sender; frozen recipient → generic error; self-transfer; daily limit across Kolkata midnight; admin has no wallet; admin authorization | Spring Boot Test, Testcontainers (real MySQL) |
| Idempotency | same key + same body → identical response, one transaction; same key + different body → 422; two identical requests in parallel → one transaction, both get the same result | same |
| Hold flow | REVIEW → approve; REVIEW → reject; approve with frozen receiver refused; reject with frozen sender allowed; expiry job refunds after 48 h; receiver can't see pending hold | same, fixed `Clock` |
| Concurrency | 50 parallel transfers from one wallet → balance never negative, entries sum to 0; A→B and B→A in parallel → no deadlock failure; transfer-to-R gets REVIEW while a hold to R is approved → no deadlock; two parallel approves → exactly one succeeds, the other 409; admin approve vs expiry job in parallel → exactly one resolution | ExecutorService + CountDownLatch |
| Simulation | `FraudSimulationTest` detection/false-positive report | JUnit |
| Invariant | after every integration test: all 4 ledger health invariants pass | shared assertion |

Testcontainers requires Docker Desktop running.

---

## 13. Configuration (`.env`)

```
DB_URL=jdbc:mysql://localhost:3306/kosh
DB_USERNAME=kosh
DB_PASSWORD=<set locally>
JWT_SECRET=<random 32+ bytes>
ADMIN_EMAIL=<admin login>
ADMIN_PASSWORD=<set locally>
KOSH_ZONE=Asia/Kolkata
```

---

## 14. Build order

| # | Milestone | Done when |
|---|---|---|
| 1 | Backend skeleton, Flyway schema, entities, system accounts | app starts, tables created |
| 2 | Auth (register, login, JWT, roles, admin seeder, admins without wallet) | login returns token; admin route rejects users |
| 3 | Ledger service, global lock order (`AccountLocker`) + top-up with limits | top-up writes 2 balanced entries |
| 4 | Transfer: facade + service, validation, limits, idempotency + fingerprint, deadlock retry | integration, idempotency and concurrency tests pass |
| 5 | Fraud engine + 7 rules + counting table + hold approve/reject | rule unit tests + hold flow tests pass |
| 6 | Hold expiry job, ledger health (4 invariants), categories, dashboard, admin endpoints | expiry + invariant tests pass |
| 7 | Security review of milestones 2–6 (`/banking-security-review`) and fixes | findings resolved or recorded |
| 8 | Frontend: auth, dashboard, send, add, history | full user flow in browser |
| 9 | Frontend: admin pages | full admin flow in browser |
| 10 | Docker Compose, GitHub Actions, README, simulation report | `docker compose up` runs everything; CI green |

---

## 15. Risks

| Risk | Mitigation |
|---|---|
| Docker Desktop not running → Testcontainers & Compose fail | start Docker before milestone 4 tests |
| Maven not installed globally | use Maven wrapper (`mvnw`) committed in repo |
| Local JDK is 23, CI uses 21 | compile with `--release 21` |
| Server time zone differs from India | all time logic uses the injected `Asia/Kolkata` `Clock` |
| Fraud rules tuned only on synthetic data | state limitation in README; thresholds configurable |

---

## 16. Decision log (grilling session, 2026-12-19)

| # | Decision | Why |
|---|---|---|
| D1 | Global lock order: user wallets by id, then system accounts | prevents the transfer-vs-approve deadlock on SYSTEM_HOLD |
| D2 | Retry once on MySQL deadlock (1213) | defense in depth, not the primary fix |
| D3 | Resolve holds by locking the transaction row; status moves forward only; second resolve → 409 | prevents double release |
| D4 | Idempotency keys per user, kept forever; new UUID per send | simple; key lives on the transaction row |
| D5 | Store request fingerprint; reused key with different request → 422 | a key means "this exact request" |
| D6 | `TransferFacade` (no tx) wraps `TransferService.execute` (@Transactional) | rollback-only transactions can't be continued |
| D7 | Replays return the original status and body | makes client retries safe |
| D8 | Business-rule failures not stored; fraud BLOCKs stored | retries after top-up work; blocks feed fraud history |
| D9 | Counting table in §7 | blocked attempts can't inflate the average |
| D10 | Daily limit = calendar day, Asia/Kolkata | understandable; midnight burst accepted |
| D11 | All time logic via injected `Clock` in Asia/Kolkata | server default zone is often UTC |
| D12 | Holds auto-refunded after 48 h, one tx per hold, reviewer SYSTEM | money never stuck; never auto-approve |
| D13 | Approve needs active receiver; refund always allowed | freezing stops outflow, not returns |
| D14 | Receiver sees nothing until approval | no tip-off, no false expectation |
| D15 | Admins have no wallet | removes conflict of interest |
| D16 | Amount ≥ ₹1, ≤ 2 decimals, reject never round, BigDecimal only | silent changes to money are bugs |
| D17 | Top-up ≤ ₹50,000 each, ≤ ₹1,00,000/day; no fraud rules | keeps simulated money realistic |
| D18 | Blocked user gets generic message + reference; rules admin-only | don't teach fraudsters the thresholds |
| D19 | 201 / 202 / 422 TRANSFER_BLOCKED / identical replay | honest, retry-safe status codes |
| D20 | Frozen/system recipient → generic error; unknown email → specific | privacy vs usability; enumeration accepted |
| D21 | Ledger health checks 4 invariants (§4) | an unchecked invariant is just a hope |
| D22 | No AI/LLM features | simpler, no network calls; `Categorizer` interface keeps v2 open |
| D23 | READ COMMITTED isolation for all connections (added 2026-12-23, milestone 3) | under MySQL's REPEATABLE READ, plain reads after a row lock can see a snapshot from before the wait, so "read history after locking" (limits, fraud context) is stale; found by a concurrency test |
| D24 | Someone else's (or a not-yet-visible) transaction → 404 TRANSACTION_NOT_FOUND, not 403 (added 2026-12-25, milestone 6) | a 403 confirms the reference exists and would let a receiver detect a pending hold (D14); cost: a less specific error for a confused user |
