# Kosh

[![CI](https://github.com/krishna17081708/kosh/actions/workflows/ci.yml/badge.svg?branch=main)](https://github.com/krishna17081708/kosh/actions/workflows/ci.yml)

A simulated digital wallet built around a **double-entry ledger** and **rule-based fraud detection**.
Users add (simulated) money and send it to each other; every rupee is recorded twice, transfers are atomic, idempotent
and safe under concurrency, suspicious transfers are held for an admin to review, and an admin can check at any time
that the books still balance.

Spring Boot 4 · Java 21 · MySQL 8 · React 19 + TypeScript · built as a learning project at Graphic Era.

> **Simulated money only.** Kosh moves no real funds and connects to no bank or payment network. "Add money" creates
> balance from a system funding account. It is an engineering exercise, not a product.

## What it demonstrates

- **Double-entry ledger.** Every transaction writes entries that sum to zero; entries are insert-only, never updated or
  deleted. Balances are a cache of the entries, and an admin endpoint checks that they still agree.
- **Correct money movement under concurrency.** Row locks in one global order, `BigDecimal` / `DECIMAL(19,2)` money,
  one database transaction per transfer, a retry on deadlock, and tests that fire 50 transfers at one wallet at once.
- **Idempotent API.** Every money-moving POST takes an `Idempotency-Key`; a retry returns the original response instead
  of moving money twice, and the same key with a different request is refused.
- **Fraud detection with human review.** Seven scored rules decide ALLOW / REVIEW / BLOCK. Held money sits in a system
  hold account until an admin approves or rejects it, or it is refunded automatically after 48 hours.
- **Admin tools.** Review queue, freeze / unfreeze with an audit trail, all transactions, fraud statistics, ledger health.
- **A frontend that is honest about money.** Every outcome says where the money is; an unknown outcome is never shown as
  a failure; retries reuse the same key.

## Architecture

```mermaid
flowchart LR
    subgraph Browser
        UI["React + TypeScript<br/>(Vite, Tailwind, TanStack Query)"]
    end
    subgraph Backend["Spring Boot: one deployable, packages by business area"]
        AUTH[auth / JWT]
        WALLET[wallet: top-up]
        TRANSFER["transfer<br/>facade → service"]
        FRAUD["fraud engine<br/>7 rules"]
        LEDGER["ledger<br/>double entry"]
        ADMIN["admin: review, freeze,<br/>health, stats"]
        JOB[hold-expiry job]
    end
    DB[(MySQL 8<br/>Flyway migrations)]

    UI -- "JSON over /api, Bearer JWT" --> AUTH
    UI --> WALLET & TRANSFER & ADMIN
    TRANSFER --> FRAUD
    TRANSFER & WALLET & ADMIN & JOB --> LEDGER
    LEDGER --> DB
```

A **modular monolith**, chosen over microservices on purpose: a transfer must update several accounts in **one database
transaction**. Splitting accounts and ledger into services would need sagas or an outbox to stay consistent, which adds
failure modes without benefit at this scale. There are no external network calls anywhere in the money path.

## How a transfer works

`POST /api/transfers` with an `Idempotency-Key`:

1. **Categorise** the note (food, travel, bills…) *before* the transaction starts, so it adds no time under locks.
2. **Look up the key.** A stored result with the same request fingerprint is replayed as-is; a different request → 422.
3. **Lock** the sender's and receiver's wallets (`SELECT … FOR UPDATE`) in one global order (user wallets by id, then
   system accounts), so two opposite transfers can't deadlock each other (D1).
4. **Check business rules after locking:** active wallets, enough balance, daily limit (calendar day, Asia/Kolkata).
5. **Build the fraud context after locking** (recent attempts, recipients, history) and score it.
6. **Post:** ALLOW moves sender → receiver (201); REVIEW moves sender → system HOLD (202); BLOCK stores the attempt with
   no entries (422, generic message).
7. **Commit**, all or nothing. A duplicate key that raced past step 2 hits a UNIQUE constraint and is replayed in a new
   transaction; a MySQL deadlock is retried once.

The details, with every trade-off, are in [`docs/PLAN.md`](docs/PLAN.md) §6.

## Key design decisions

All 24 decisions, with reasons, are in [`docs/PLAN.md`](docs/PLAN.md) §16. The ones that matter most, and what they cost:

| Decision | Why | Cost |
|---|---|---|
| Lock wallets in one global order (D1), retry once on deadlock (D2) | opposite transfers and hold approvals can't deadlock | every money path must follow the order; the retry is only a safety net |
| `READ COMMITTED` for every connection (D23) | under MySQL's default `REPEATABLE READ`, reads after waiting for a lock saw a stale snapshot; a test caught 3 × ₹50,000 passing a ₹1,00,000 daily limit | reads within one transaction can see different commits; reports that need one snapshot opt back into `REPEATABLE READ` |
| Idempotency key per user, with a request fingerprint (D4, D5, D7) | client retries are always safe | keys are kept forever (one column on the transaction row) |
| Fraud BLOCKs are stored; business-rule failures are not (D8) | blocked attempts feed velocity rules; a user who tops up can simply retry | "insufficient balance" leaves no trace for analytics |
| Held money leaves the sender at once (into a hold account) | it can't be spent twice while under review | the honest sender waits up to 48 h without the money |
| Holds expire into a refund, never an approval (D12) | money is never stuck, and nothing is approved without a person | a fraudster's held transfer simply returns after 48 h |
| Admins have no wallet (D15) | no conflict of interest | admins need separate user accounts to use the wallet |
| Generic message for blocked transfers; rules visible to admins only (D18) | don't teach fraudsters the thresholds | a legitimate blocked user gets less explanation |
| Someone else's transaction is 404, not 403 (D24) | a 403 would confirm that a pending hold exists | a less specific error for a confused user |
| JWT in `sessionStorage`, stateless tokens | simple, per-tab sessions, no CSRF exposure (no cookies) | a token can't be revoked before it expires (1 h); XSS would expose it, so the UI never renders user text as HTML |

## Fraud detection

Seven rules add points; 0–39 ALLOW, 40–69 REVIEW, 70+ BLOCK. Points and thresholds are configuration
(`application.yml`), not code.

| Rule | Points | Fires when |
|---|---:|---|
| LARGE_AMOUNT | 35 | > 5 × the sender's average completed transfer (or > ₹20,000 with fewer than 3 transfers) |
| HIGH_VELOCITY | 30 | more than 5 attempts in 10 minutes |
| FAN_OUT | 30 | 5 or more distinct recipients in an hour |
| NEW_RECIPIENT_LARGE | 25 | first transfer to this recipient, over ₹10,000 |
| NEW_ACCOUNT | 20 | account younger than 24 h, amount over ₹5,000 |
| BALANCE_DRAIN | 15 | more than 90% of the balance, over ₹1,000 |
| ODD_HOURS | 10 | between 01:00 and 05:00 India time |

### Simulation results

`FraudSimulationTest` runs the real rules, with the configured points, over 4,200 labelled synthetic transfers (fixed
seed, reproducible). Full report: [`docs/fraud-simulation-report.md`](docs/fraud-simulation-report.md).

| Scenario | Truth | Flagged (REVIEW or BLOCK) |
|---|---|---:|
| Account-takeover cash-out | fraud | 100% |
| New-account cash-out | fraud | 93.3% |
| Mule fan-out | fraud | 76.3% |
| Low-and-slow takeover (small chunks, normal pace) | fraud | **0%** |
| Big one-off purchase to a new merchant | legit | **99%** (held for review) |
| Bill splitting with friends | legit | 30.5% |
| Everyday payment, new user's first payment, night owl | legit | 0% |

Overall on this mix: detection rate 67.4%, false-positive rate 11.9%. **Read these with care:**
- The scenarios were written alongside the rules and share their assumptions. They show how the engine *behaves*,
  not how well it would catch real fraud; that needs labelled real data.
- The overall rates depend entirely on the scenario mix chosen; the per-scenario rows are the meaningful numbers.
- The low-and-slow row is the rules' blind spot, and the big-purchase row is their main cost to honest users.
- If fraud were 0.5% of real traffic, these rates would mean only about 1 in 36 flagged transfers is actually fraud.

## Running it

### Development (verified)

Needs Java 21+, Node 20.19+ or 22.12+ (built with Node 24), and a MySQL 8 database.

1. Copy `.env.example` to `.env` in the repository root and fill in the values. `.env` is git-ignored: never commit it.
2. Backend (port 8081; Flyway creates the schema and an admin user on first start):
   ```
   cd backend
   ./mvnw spring-boot:run
   ```
3. Frontend (port 5173; proxies `/api` to the backend, so no CORS is needed):
   ```
   cd frontend
   npm install
   npm run dev
   ```
4. Open http://localhost:5173, register a user, add money, send money. Sign in with the admin account from `.env` to
   reach the admin pages.

### Docker Compose (verified 2026-12-26)

Needs Docker, plus the same Java and Node as above: the jar and the frontend files are built on your machine and the
images only package them (building inside Docker was too slow on the network this was developed on; see the comment in
`backend/Dockerfile`).

1. In `.env`, also fill in `MYSQL_ROOT_PASSWORD`, `KOSH_MIGRATOR_PASSWORD` and `KOSH_APP_PASSWORD` (letters and
   digits only). Compose refuses to start without them.
2. Build and start:
   ```
   powershell -ExecutionPolicy Bypass -File scripts/build.ps1
   docker compose up -d
   ```
3. Open http://localhost:8088 (change it with `KOSH_WEB_PORT`).

What runs:
- **mysql** (8.4, data in the `mysql-data` volume). A first-start script creates two users: `kosh_migrator`, which
  Flyway uses to create the schema, and `kosh_app`, which the running app uses and which can only read and write rows
  (`SELECT, INSERT, UPDATE, DELETE`), not change tables.
- **backend**, started only once MySQL reports healthy. It has no published port: the only way in is through nginx.
- **frontend**: nginx serving the built app, forwarding `/api` to the backend and sending a Content-Security-Policy
  (`frame-ancestors 'none'`, scripts and styles from Kosh only), `X-Frame-Options: DENY`, `nosniff` and
  `Referrer-Policy: no-referrer`.

Checked on 2026-12-26 with throwaway secrets: the stack started with Flyway applying V1–V3; the headers above are on
the page and the assets; register, add money and the dashboard chart worked in a browser with no console errors; `DROP
TABLE` as `kosh_app` was denied; 20 failed logins from one client got 429 even with a different forged
`X-Forwarded-For` on each, while a client at another IP still got a normal 401.

## Tests

```
cd backend && ./mvnw test      # needs Docker running (Testcontainers starts a real MySQL 8)
cd frontend && npm test
```

- **Backend:** unit tests (rules, engine, categoriser, money validation), integration tests against a real MySQL
  (register/login, top-up, transfers, holds, freezing, admin views, ledger health), idempotency tests, and concurrency
  tests (parallel transfers from one wallet, opposite transfers, parallel approvals, approval vs. expiry). Key mechanisms
  were checked by removing them and watching the test fail. Last full run (2026-12-26, `mvnw verify`): 95 tests
  passing, including the 2 fraud simulation tests.
- **Frontend:** 52 component and unit tests (Vitest + Testing Library): routing and guards, the money pages' retry
  behaviour, dashboard states, admin confirmations.
- **CI** (`.github/workflows/ci.yml`): every push runs the backend suite on Java 21, the frontend lint, tests and build,
  then builds both Docker images from those outputs. All three jobs passed on GitHub on 2026-12-26; the badge at
  the top shows the latest result.

## Security

Reviewed twice (the backend in milestone 7, the admin UI in milestone 9); findings, fixes and open items are in
[`docs/learning/security-reviews.md`](docs/learning/security-reviews.md). In short: BCrypt passwords, signed JWTs with
a fixed algorithm and expiry, server-side role checks on every admin route, admins can't move money, login rate
limiting per email + IP and per IP, an audit trail for freezes, no user text rendered as HTML. Known accepted
limitations: tokens can't be revoked before expiry, and admin actions don't ask for the password again.

## Limitations

- Simulated money; no KYC, no real payment rails, no multi-currency.
- Fraud rules tuned on synthetic data only (see above).
- One application instance: the login rate limiter keeps its counts in memory.
- The ledger health check scans every entry; at large scale it would run incrementally or on a replica.
- Offset pagination; deep pages get slower on a very large ledger (keyset pagination would fix this).

## Repository layout

```
backend/    Spring Boot app (com.kosh.*: auth, account, wallet, transfer, ledger, fraud, category, history,
            dashboard, admin), Flyway migrations, tests
frontend/   React + TypeScript app (api, auth, dashboard, money, history, admin, ui)
docs/       PLAN.md (design and decisions), fraud simulation report, learning notes and security reviews
PRODUCT.md  who the screens are for and how they speak
DESIGN.md   the design system as built
```
