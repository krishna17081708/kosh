# Kosh learning progress

## 2026-12-20: Milestone 1 (backend skeleton, schema, entities, system accounts)
- Built: Spring Boot 4.2.1 skeleton + Maven wrapper; config from `.env`; Flyway V1 (5 tables, CHECK/UNIQUE/FK)
  and V2 (system accounts + functional unique index); entities User, Account, LedgerTransaction, LedgerEntry,
  FraudAssessment; AccountRepository; SystemAccounts startup check. 10 tests passing.
- Concepts covered: auto-configuration and starters; externalised config and fail-fast; Flyway migrations and
  checksums; DB constraints as a second line of defense; JPA mapping, `ddl-auto=validate`; encapsulation (no setters,
  protected constructor, factory methods); rich domain model (forward-only status); `@Immutable` append-only entries;
  persistence context / first-level cache (`flush` vs `clear`); derived queries; reference data in migrations.
- Debugging done: DataSource auto-config error; MySQL 1045 (user never created: checked evidence instead of belief);
  port 8080 held by Oracle TNSLSNR (found the owner before changing port).
- Check answers: solid: Flyway checksum (new V2 file); leaked secret stays in Git history; no `setBalance` breaks
  "balance = sum of entries"; protected constructor prevents invalid accounts; schema-validation prediction.
  partial: why Hibernate shouldn't manage schema (said security; main reasons control/history/reproducibility);
  which dependency triggers DataSource auto-config (said MySQL driver; it's the JPA/Flyway starters).
  missing: `0.1 + 0.2` with double (said 0.3); `em.clear()` (answer given after hints).
- Open gaps to revisit:
  - Why the database constraint is still needed when Java checks at startup (Step 5 check, skipped; answer given).
  - Why `flush()` must come before `clear()` (self-check, not answered).
  - Why `new BigDecimal("0.00")` not `new BigDecimal(0.00)`, and `signum()` vs `equals(BigDecimal.ZERO)` (not answered).
- Practice: LedgerEntryTest (done; review notes: consistent assertion style, unused variable).
  Fix EntityMappingTest after V2 (skipped: Claude fixed it).
- Checkpoint (2026-12-21):
  - Q1 startup flow: correctness solid (config → DB → Flyway → Hibernate validate → SystemAccounts);
    depth partial (Flyway validates checksums of applied migrations before migrating; not mentioned);
    failure modes partial (only SystemAccounts; each stage stops startup on failure).
  - Q2 decisions: Flyway (solid why, missing cost); no setBalance (solid why, missing cost);
    ids vs @ManyToOne (missing); BigDecimal (partial: binary fractions, missing cost).
  - Q3 failure mode: partial. Named ck_accounts_owner correctly; did not explain the money impact.
  - Overall: understands WHAT and mostly WHY; weakest on TRADE-OFFS (the cost of each decision).
- Practice assigned: test that MySQL rejects a USER_WALLET with balance -1.00 (ck_accounts_wallet_non_negative),
  using a native INSERT in a @Transactional test and assertThrows. (status: pending)
- Focus for milestone 2: state the cost of every decision, not only the benefit.

## 2026-12-23: Milestone 2 (authentication)
- Built: Spring Security stateless filter chain (URL rules, JSON 401/403); BCrypt `PasswordEncoder`;
  `POST /api/auth/register` (DTO + Bean Validation, user + wallet in one transaction, EMAIL_TAKEN 409);
  `GlobalExceptionHandler` `{code, message, timestamp}`; `ClockConfig` (D11); `JwtService` (Nimbus, HS256, 1 h,
  issuer + expiry checked, key ≥ 32 bytes); `POST /api/auth/login` (same 401 for unknown email / wrong password,
  dummy-hash timing protection); `JwtAuthFilter` (verify first, principal = id + role from claims);
  `GET /api/me` (wallet null for admins); `AdminSeeder` (no wallet, D15; refuses to promote an existing USER).
  28 tests passing.
- Concepts covered: filter chain and rule order; 401 vs 403 (and what the client does for each); CSRF and why
  Bearer tokens avoid it; hashing vs encryption; salt and cost factor; DTOs vs entities (mass assignment);
  validation runs before the service (compact-constructor normalisation, found via a failing test);
  `saveAndFlush` + UNIQUE constraint for the duplicate-email race; JWT structure and stateless trade-offs;
  user enumeration (message + timing); why the filter is not a `@Component`; why the seeder is not a migration.
- Step checks: solid: 401 vs 403 definitions; hashing only needs comparison; JWT flow; hash-before-check
  wastes CPU (reasoning). partial: hashing vs encryption (missed "reversible key lives next to the data");
  401/403 client action (missing); prediction for USER on admin route (missed "filter runs before MVC");
  check of the hash order (reasoned in principle, did not read the code). missing: cost of stateless JWT
  (gave a benefit twice; revocation answer "invalidate on server" assumed state that doesn't exist).
- Developer's own design (filter + jjwt + AuthenticationManager) reviewed: structure right; order wrong
  (load user before verifying token); not aware that a `@Component` filter is registered twice.
- Skipped at developer's request: salt test (Step 2), test-writing practice; developer asked for bigger steps.
- Open gaps to revisit: state the COST of each decision (still the main gap); revocation options and their cost;
  money in JSON as number vs string (decide in milestone 3).
- Checkpoint: pending (questions asked 2026-12-23).

## 2026-12-23: Milestone 3 (ledger service, lock order, top-up)
- Built: `Account.apply` (only way a balance changes; wallet ≥ 0; reject, never round); `AccountLocker`
  (SELECT … FOR UPDATE one row at a time, wallets ascending then FUNDING then HOLD; `Propagation.MANDATORY`);
  `LedgerService.post` (legs sum to zero, accounts must be locked, validate before writing); `POST /api/wallet/topup`
  (lock → check frozen + today's Kolkata-day total → post; ₹50,000 / ₹1,00,000 configurable; USER-only);
  concurrency + atomicity tests; READ COMMITTED isolation (new decision D23). 42 tests passing.
- Concepts covered: lost update; validation vs locking (each thread has its own copy); deadlock and global lock order;
  pessimistic vs optimistic locking and hot rows; double entry (FUNDING negative = money ever created);
  `balance_after` trade-off; dirty checking; check-then-act after the lock; index range scans and write cost;
  MySQL REPEATABLE READ snapshots vs locking reads; testing the test (tests fail without the lock).
- Real bugs found: tests collided with a manually registered user (shared dev DB → unique test emails);
  3 × ₹50,000 concurrent top-ups all passed a ₹1,00,000 daily limit (stale snapshot under REPEATABLE READ → D23).
- Diagnostic answers: solid: locking serialises the two top-ups; double-entry legs (typo +10,000).
  missing: final balance without a lock (1500, ₹500 lost); cost of locking (third time); why FUNDING is negative
  (answer given).
- Open gaps to revisit: the COST of each decision (still the main gap); idempotency for top-up (milestone 4);
  money as JSON number vs string (before milestone 8).
- Checkpoint: DEFERRED by the developer (milestone 2 and 3 checkpoints both pending, 2026-12-25). Must be done
  before milestone 4 is marked complete.

## 2026-12-25: Milestone 4 (transfers: idempotency, facade, deadlock retry, concurrency)
- Built: Testcontainers MySQL 8.4 for every Spring test (`@ServiceConnection`, one shared container, Flyway migrates
  from empty; tests no longer touch the dev DB); `POST /api/transfers` (`TransferService.execute`, one attempt in one
  transaction: per-transfer limit, recipient exists, not self, recipient active wallet → generic RECIPIENT_UNAVAILABLE,
  sender active, balance, daily limit; both wallets locked in global order before the checks; failures store nothing,
  D8; new code TRANSFER_LIMIT_EXCEEDED, limits ₹50,000 / ₹1,00,000); required `Idempotency-Key` header +
  `RequestFingerprint` (SHA-256 of recipient + amount at scale 2 + note; same key + same request → replay,
  different request → 422 IDEMPOTENCY_KEY_REUSED, D4/D5/D7); `TransferFacade` with no transaction (UNIQUE(user, key)
  race → replay the winner in a new read-only transaction; retry once on MySQL 1213 only, D2/D6); concurrency tests
  with a shared `ConcurrentRun` helper and ledger invariants 1–2 asserted after each. 53 tests passing.
- Verified by removing the mechanism (from the commit records): without the duplicate-key catch the same-key race
  test fails ("Duplicate entry … uk_transactions_idempotency"); with wallets locked in request order instead of
  global order the opposing A↔B test fails (19 MySQL deadlocks). 50 parallel ₹30 transfers from ₹1,000: exactly 33
  succeed, 17 INSUFFICIENT_BALANCE, balance never negative.
- Concepts covered: real DB in tests vs H2; idempotency keys and request fingerprints; rollback-only transactions and
  why recovery must sit outside them; replay in a new transaction; retry only on deadlock, not on lock-wait timeout.
- Open gaps: diagnostic checks not answered (where idempotency state is stored; why rollback-only blocks
  catch-and-continue); money as JSON number vs string (before milestone 8).
- Added 2026-12-25: Idempotency-Key on top-up (closes the PLAN §9 gap). Lookup runs AFTER the wallet lock, so
  same-key requests queue and the second sees the first's committed row (READ COMMITTED): no facade needed.
  SYSTEM_FUNDING is locked only for a real top-up (wallet then FUNDING, still D1). Replay returns the original body,
  balance = the wallet entry's balance_after. Fingerprint prefixed "TOPUP" so a transfer key reused here is 422.
  Verified: with the lookup moved before the lock, the 10-same-key test fails (Duplicate entry on
  uk_transactions_idempotency). 56 tests passing. Developer answered Q1 (duplicate top-up) correctly but shallowly;
  Q2 (why lookup-after-lock removes the race, and its cost) revealed on request: gap to revisit.
- Checkpoint: pending.
- Check question (why keep UNIQUE (user, key) when the wallet lock serialises): answer given at the developer's request.
- Checkpoints for milestones 2, 3 and 4: DEFERRED again by the developer (2026-12-25), who chose to start
  milestone 5. Still pending; briefings for an outside tutor are in docs/learning/milestone-{3,4}-briefing.md.

## 2026-12-25: Milestone 5 (fraud engine, holds)
- Step 1 built: `FraudContext` (record, filled once per transfer after locking), `FraudRule` interface (name +
  optional admin-only detail; no points), the 7 rules in `FraudRules` (static nested @Components), `FraudEngine`
  (List<FraudRule> injected = open/closed; sums points from config; ALLOW < 40 ≤ REVIEW < 70 ≤ BLOCK; refuses to start
  if config and rules disagree), `FraudProperties` (kosh.fraud.*, map keys bracketed). 64 tests passing.
- Decisions: points in config, trigger values as constants (cost: changing ₹20,000 needs a code change);
  comparisons multiply instead of dividing (no rounding at the boundary); `sentToRecipientBefore` counts COMPLETED
  only (D9 doesn't say; a held or blocked transfer shouldn't make a recipient "known").
- Known limitation: failed business checks are not stored (D8), so they don't count toward HIGH_VELOCITY.
- Diagnostic questions for milestone 5: skipped at the developer's request ("start building").
- Step 1 check (context built before vs after the lock): answer given at the developer's request.
- Step 2 built: `FraudContextBuilder` (D9 counting: every stored attempt → velocity/fan-out, only COMPLETED →
  average and "known recipient"); engine wired into `TransferService` after the checks: ALLOW posts sender →
  receiver, REVIEW locks SYSTEM_HOLD (last in D1 order) and posts sender → HOLD, BLOCK stores the row with no
  entries and is NOT an exception (so it commits); an assessment is stored for every decision.
  Controller returns `ResponseEntity`: 201 / 202 / 422 `TransferBlockedResponse` (code, generic message,
  reference, timestamp; no rule details, D18). Replays return the ORIGINAL outcome from the assessment's decision
  (D7), and `createdAt` is truncated to microseconds so a replay matches what MySQL DATETIME(6) stores.
  Tests: noon Kolkata test clock (ODD_HOURS would otherwise make night runs flaky); TransferTest runs with fraud
  thresholds out of reach (cost: a second Spring context); FraudFlowTest covers ALLOW/REVIEW/BLOCK, replays and
  the counting table. Verified: counting test fails when the average counts every attempt. 68 tests passing.
- Step 2 check (why debit the sender at hold time): answer given at the developer's request.
- Step 3 built: `HoldReviewService.resolve` (lock the original transaction row FOR UPDATE → status must be
  PENDING_REVIEW else 409 ALREADY_RESOLVED → lock the one wallet then SYSTEM_HOLD (D1) → approve needs an ACTIVE
  receiver else 422 RECEIVER_NOT_ACTIVE (D13) → post HOLD_RELEASE or HOLD_REFUND as a NEW transaction linked by
  related_transaction_id → original forward to COMPLETED/REJECTED, assessment records outcome + reviewer);
  `AdminFraudController` POST /api/admin/fraud/{reference}/approve|reject (reviewer id from the token; no
  Idempotency-Key because a retried resolve gets 409). EXPIRED outcome is supported for the milestone 6 job.
  Tests: HoldReviewTest (approve, reject, 409 on second resolve, 403 for USER, 404, 409 for a never-held transfer);
  HoldConcurrencyTest (two parallel approves → one wins, one 409; approve vs reject race → money exists once).
  Verified: without the row lock both parallel approves succeed (double release). 73 tests passing.
- Step 4 (PLAN §12 concurrency): 5 approvals of holds to R + 5 new held transfers to R, all in parallel → all 10
  succeed, R gets exactly the 5 approved, invariants 1–2 hold. Verified: with approve locking SYSTEM_HOLD before the
  wallet (D1 broken), 3 of 3 runs failed with 10 MySQL deadlocks each, even with the one deadlock retry (D2): the
  retry is defence in depth, the lock order is the fix. 74 tests passing.
- Not tested yet: approve refused for a frozen receiver, reject allowed for a frozen sender (need the
  milestone 6 freeze feature); hold expiry (milestone 6).
- Checkpoint: pending.
- Milestone 5 checkpoint: still pending (developer started milestone 6 first, 2026-12-25). Briefing for an outside
  tutor: docs/learning/milestone-5-briefing.md.

## 2026-12-25: Milestone 6 (expiry, ledger health, categories, history, admin)
- Diagnostic questions (expiry vs approve race; a bug that breaks invariant 3 only): answers given at the
  developer's request.
- Step 1 built: `Account.setFrozen` (user wallets only, idempotent, on a locked row); `AccountAdminService`
  (locks the wallet like a money operation, 404 ACCOUNT_NOT_FOUND, 422 NOT_A_USER_WALLET);
  `POST /api/admin/accounts/{id}/freeze|unfreeze`; `GET /api/admin/users` (newest first by id, two queries per page
  instead of N+1, own `PageResponse` instead of serialising PageImpl, max page size 100, no password hash).
  Tests: frozen wallet can't send, top up or receive (sender gets generic RECIPIENT_UNAVAILABLE) until unfrozen;
  approve refused for a frozen receiver, reject refunds a frozen sender (the deferred D13 tests); admin-only,
  system accounts refused. AuthFlowTest updated: /api/admin/users now exists, so ADMIN gets 200 instead of 404.
  77 tests passing.
- Step 1 check (existsById then lock): answer given at the developer's request.
- Step 2 built: `HoldExpiryJob` (`@Scheduled` fixedDelay PT15M, not @Transactional: each hold resolved in its own
  transaction via `HoldReviewService.resolve(…, EXPIRED, SYSTEM, null)`; ALREADY_RESOLVED skipped; other errors
  logged and the batch continues; batch of 100 oldest first via INDEX (status, created_at)); `HoldProperties`
  (expire-after PT48H, check-every PT15M); `SchedulingConfig` switch (`kosh.scheduling.enabled`, off in Maven tests
  via surefire); `TestClock` (ticking, shifted to noon, `advance`/`reset`; reset after each test because the Spring
  context and its clock are cached across classes). Tests: 47 h 59 min not expired, 48 h 01 min refunded with
  EXPIRED/SYSTEM/no reviewer; admin approve vs expiry racing → exactly one wins. Verified separately that the app
  context starts with scheduling ON and registers HoldExpiryJob.run (throwaway test, deleted). 79 tests passing.
- Step 2 check (@Transactional on the job): answer given at the developer's request (joins → one failure rolls back
  all, locks held for the batch, and self-invocation would skip the annotation in production but not in tests).
- Step 3 built: `LedgerHealthService.check()` (4 invariants: entries sum to 0 overall and per transaction; balance =
  entries per account; SYSTEM_HOLD = sum of PENDING_REVIEW transfers; no hold pending past 48 h + 15 min), run as
  ONE read-only REPEATABLE READ transaction so all queries see the same snapshot (false mismatches impossible while
  transfers commit); `GET /api/admin/ledger/health` (always 200, `healthy` flag + per-invariant detail, first 10 bad
  ids). Tests: shared test DB is healthy after all other tests' committed data and real activity; raw-SQL corruption
  trips exactly the matching invariant(s). 81 tests passing. NOT verified by a test: that REPEATABLE READ prevents a
  false alarm under concurrent commits (hard to force deterministically).
- Step 3 check (stale balance from the first-level cache?): answer given at the developer's request (no: one
  persistence context per transaction with open-in-view off; only a second-level cache could serve stale data).
- Step 4 built: `Categorizer` interface (dependency inversion) + `KeywordCategorizer` (whole-word, case-insensitive
  with Locale.ROOT, priority order RENT > BILLS > FOOD > TRAVEL > SHOPPING, default OTHER); run in `TransferFacade`
  BEFORE the transaction and once per request (not per retry); stored via `tx.describe(note, category)`.
  Tests: categories, substrings don't match ("parents" ≠ rent), null/blank → OTHER, priority on two matches; a real
  transfer with note "lunch" is stored as FOOD. 84 tests passing.
- Step 4 check (stored vs computed category): answer given at the developer's request.
- Step 5 built: one visibility rule (`VISIBLE_TO_WALLET`: outgoing TOPUP/TRANSFER in any status, incoming only
  COMPLETED; HOLD_RELEASE/HOLD_REFUND never listed) reused by `GET /api/transactions` (newest first, ?type, paging),
  `GET /api/transactions/{ref}` and `GET /api/dashboard/summary?days=1..90` (balance, on-hold total, every Kolkata day
  with money in/out of COMPLETED rows only, spending by category). Day grouping in Java (MySQL CONVERT_TZ needs
  time-zone tables). Counterparty emails in 2 queries per page. Endpoints USER-only.
  Someone else's transaction → 404, not 403 (developer confirmed 2026-12-25; recorded as D24, PLAN §9 updated): the
  response never confirms a reference exists, and a receiver can't detect a pending hold (D14).
  Tests: sender sees all 3 rows, receiver only the completed one (and 404 on the hold), stranger 404, filter, paging;
  after approval the receiver sees the transfer once and no settlement row; admin 403; dashboard totals exclude the
  hold. 87 tests passing.
- Step 5 check (can the dashboard's three reads disagree?): answer given at the developer's request (yes, briefly,
  under READ COMMITTED if a transfer commits between them). Applied in step 6: `DashboardService.summary` now runs at
  REPEATABLE READ (one snapshot, plain reads take no locks; cost: a few-ms-old snapshot and short undo retention).
- Step 6 built (admin views, ADMIN-only): `GET /api/admin/transactions?status&page&size` (every transaction incl.
  blocked, holds and settlement rows; newest first; accounts labelled by owner email or system type name, 2 queries
  per page), `GET /api/admin/fraud/queue` (held transfers oldest first with score, triggered rules and
  expiresAt = createdAt + kosh.holds.expire-after; 3 queries per page), `GET /api/admin/fraud/stats` (decision counts,
  review outcomes, rule hits; aggregated in MySQL, rule hits via a native `JSON_TABLE` query: MySQL 8+ only).
  Tests (`AdminViewsTest`): stats asserted as deltas because the test DB is shared; queue item score 45, both rules,
  48 h expiry; BLOCKED filter returns only blocked rows; FUNDING label on a top-up; USER 403 on all three; unknown
  status 400. My first story wrongly expected NEW_ACCOUNT on a ₹300 transfer (it needs > ₹5,000); the test caught it.
  89 tests passing. Milestone 6 is code-complete.
- Known limitation: stats are all-time; no date window yet. Fine for a simulation, slow on a very large table.
- Known limitation: more than 100 due holds in one run → the rest wait 15 min more (could break invariant 4's
  "48 h + one interval" bound at large volume).
- Known gap: no audit record of WHO froze an account (only fraud reviews record the reviewer). Candidate for the
  milestone 7 security review.
- Checkpoint: pending.

## 2026-12-25: Milestone 7 (security review of milestones 2–6)
- Review recorded in `docs/learning/security-reviews.md`: 0 critical, 0 high, 2 medium, 5 low.
- Stats check (do three reads under READ COMMITTED matter?): answer given at the developer's request (they can
  disagree by a row; harmless for trend numbers; pay for a snapshot only when numbers are compared to decide something).
- Fixed #2 (freeze audit, 90 tests passing), the developer's choice: audit row in the same transaction as the change, actor from the
  token, only real changes recorded. Concepts: non-repudiation, append-only audit tables, atomic audit.
- Freeze-audit check (deleting an admin with audit rows): answer given at the developer's request (the FK blocks
  it; never SET NULL; disable users instead of deleting).
- Fixed #1 (login rate limit, 93 tests passing), per (email + IP) and per IP, checked before BCrypt. Concepts: online vs offline brute
  force, why per-IP-only and per-email-only each fail, lockout as a DoS, spoofable X-Forwarded-For, in-memory state
  vs multiple instances.
- Deferred by the developer (2026-12-25): #3 DB grants, #5 forged-token tests, #6 crash logs, #7 CORS. Was open: #3 DB grants for append-only ledger, #4 token revocation (accepted), #5 forged-token
  tests, #6 crash logs in .gitignore, #7 CORS before milestone 8.
- Practice assigned: write the forged-token tests (#5) in `JwtServiceTest` (status: pending).
- Checkpoint: pending (milestones 2–7).

## 2026-12-25: Milestone 8 (frontend: auth, dashboard, send, add, history)
- Diagnostic questions answered at the developer's request: JWT storage (memory / localStorage / httpOnly cookie;
  Kosh uses sessionStorage: survives refresh, readable by XSS like localStorage, so the defence is no XSS + 1 h
  tokens; cookie rejected because it needs CSRF protection and backend changes) and Idempotency-Key on the client
  (same key on retry, new key for a new intent: after a final answer or a changed form).
- Step 1 built: `frontend/` scaffolded with create-vite 9.4.2 (React 19, TypeScript 7, Vite 8, oxlint), demo content
  removed, Vite dev proxy `/api` → `http://localhost:8081` (`KOSH_API_URL` overrides), `strictPort` 5173.
  Verified: `npm run build` and `npm run lint` pass; in the browser, a fetch from localhost:5173 to `/api/auth/login`
  reached Spring Boot (401 INVALID_CREDENTIALS JSON). The `Access-Control-Allow-Origin` header seen there comes from
  Vite's dev server (localhost origins only); the backend sends none (checked with curl and a foreign Origin).
  Security finding #7 (CORS) is therefore not needed in development.
- Step 1 check (frontend and API on different domains): answer given at the developer's request (CORS config allowing
  the exact origin, methods and headers; preflight OPTIONS for JSON/Authorization requests; still no CSRF because the
  token is a header our code adds, not a cookie the browser attaches).
- Step 2 built with the `impeccable` skill (engine disabled; Launcher-unavailable path, no scripts run):
  `PRODUCT.md` from an init interview (primary users = reviewers of the project; calm, plain voice; WCAG 2.2 AA);
  look chosen by the developer: "The usual" fintech standard, quality bar Wise (recorded as a brand commitment);
  direction contract in `.impeccable/surfaces/user-app.md` (written by hand, `seed: none (pinned)`).
  Tailwind 4.3.5 via `@tailwindcss/vite`; tokens in `frontend/src/index.css` `@theme`: canvas/surface, two text levels,
  one indigo accent, a 4-status vocabulary (word + colour), card radius 12 px, control radius 8 px, one card shadow,
  global focus ring, themed selection and caret. Contrast computed for every pair; two failures fixed before shipping
  (lightest grey text 4.43:1 on canvas → token removed; input border 2.54:1 → #858b96, 3.4:1).
  Verified in the browser: computed colours, radii, shadow, tabular figures, keyboard focus ring.
  DESIGN.md is written at the end of the milestone from the built screens (impeccable documents the built world).
- Step 2 check (amber text on white): answer given at the developer's request (~2.1:1, fails; yellow/amber are bright
  because luminance is dominated by green; keep warmth with dark amber on a tint, or a ≥3:1 amber marker beside ink).
- Step 3 built (API layer): `api/types.ts` (TS mirrors of the DTOs), `api/errors.ts` (`ApiError` with status + backend
  code; status 0 = no HTTP answer), `auth/tokenStore.ts` (sessionStorage with an in-memory fallback, subscribe for
  sign-out), `api/client.ts` (the only `fetch`: token + Idempotency-Key headers, JSON, 401 with a token → sign out
  everywhere), `api/endpoints.ts` (transfer outcomes as a discriminated union; BLOCKED 422 returned, not thrown),
  `lib/money.ts` (amounts sent as the typed string, validated in whole paise; display via Intl en-IN, lakh grouping),
  `api/idempotency.ts`, TanStack Query (`queryClient`: GETs retry 5xx/network twice, never 4xx; mutations never
  auto-retry). Checked live first: Spring accepts `"amount":"10.10"` and returns amounts as JSON numbers.
  Vitest + jsdom: 11 tests (headers, error mapping, 401 sign-out vs failed login, network error, transfer outcomes,
  amount parsing, rupee formatting). Build type-check caught a test reading fields of an `unknown` catch value (fixed).
  Verified live through the Vite proxy with the real modules: register, login, me, top-up replayed with the same key
  (same reference, balance 50,000 not 100,000), dashboard, history, invalid token → 401 and token cleared.
- Step 3 check (status 0 vs 500 on send money): answer given at the developer's request (0 = outcome unknown, the
  request may have committed; tell the user it may have gone through and offer "Try again" that reuses the SAME key,
  so a replay returns the original result instead of paying twice).
- Step 4 built (routing and sign-in): React Router 8.5.5, `AuthProvider` (token = source of truth, profile and role
  from GET /api/me, never decoded from the JWT; sign-out anywhere clears the query cache), `RequireRole` /
  `RequireSignedOut` guards (UI only, the backend still checks every request), `AppShell` (skip link, NavLink
  `aria-current`, nav on its own row below 768 px), Login (codes → calm messages; returns to the page first asked
  for), Register (client checks mirror RegisterRequest incl. 72 BCrypt bytes; focus moves to the first invalid field;
  EMAIL_TAKEN as a field error; signs in after registering), placeholders for steps 5-7 and the admin area (M9).
  Testing Library: 5 component tests (16 frontend tests total). Mechanism check: making sign-in ignore the remembered
  page failed the "returns to the page first asked for" test; restored.
  Verified in the browser against the real backend: /history signed out → /login; empty register → 3 invalid fields,
  focus on Full name; register → dashboard with token; sign out → /login, token gone; duplicate email → field error,
  focus on Email; wrong password → alert; sign in → dashboard; reload keeps the session; /login while signed in → /.
  Not verified: the admin redirect in the browser (needs the seeded admin's password, which stays in .env).
- Step 4 check (frozen while signed in): answer given at the developer's request (the next money request gets the
  server's 422 ACCOUNT_FROZEN; /api/me says FROZEN on the next reload or refetch; the UI may lag, the server never does).
- Step 5 built (dashboard), chart forms chosen with the `dataviz` skill and checked against impeccable's craft floor:
  balance card (hero figure, on-hold amount, Send / Add money), money in vs out as a diverging column chart on ONE
  scale (rejected: two lines on two axes), spending by category as ranked one-hue bars (rejected: donut), 5 recent
  transactions. Chart colours validated with the dataviz script (CVD ΔE 26.6, normal 35.2; money-out orange 2.88:1 on
  white, so a legend and a "Show as table" view ship as relief). Hover tooltip and the same readout by keyboard
  (arrow keys + polite live region). Each card has its own loading / empty / error-with-retry state. Displayed totals
  are added in whole paise (`sumForDisplay`); blocked and refunded rows show no minus sign; dates in India time.
  6 new tests (21 frontend total). Mechanism check: removing the "no sign for blocked/refunded" rule failed the
  dashboard test; restored. Honest limit: the paise sum is proven by its unit test, not by the dashboard test, because
  formatting to 2 decimals hides float error for small sums.
  Verified in the browser with real data (top-up ₹50,000, transfers ₹300 "lunch" → Food and ₹1,200.50 "electricity
  bill" → Bills): balance ₹48,499.50, totals, tooltip on hover, ranked categories, signed rows. First render showed
  colliding axis labels (₹0 and ₹1.5K); fixed by placing each label on its gridline and dropping one within 12% of zero.
  Not verified in the browser: an on-hold row and the frozen-wallet notice (covered in step 6 and by the backend tests).
- Step 5 check (two requests can disagree): answer given at the developer's request (a transfer committing between
  the summary and the history request shows in one and not the other; REPEATABLE READ only spans one DB transaction,
  i.e. one request; fixes are one combined endpoint (cost: a bigger, coupled response) or accepting it and refetching
  after every money action, which Kosh does).
- Step 6 built (Add money, Send money): `useMoneyIntent` (an intent = one key + the exact body; `retry()` resends
  both unchanged; a 4xx or success ends the intent; a ref blocks a second request before React re-renders),
  `messages.ts` (backend codes → plain words on the right field), `OutcomeParts` (result panel takes focus; unknown
  outcome locks the form so only "Try again" with the same key is possible), Send money with three outcomes
  (Completed / On hold with what happens next / Blocked with reference and no fraud details, D18), Add money
  showing the server's new balance. All money queries refetched after every action.
  8 new tests (29 frontend total). Mechanism checks: a retry with a new key failed the same-key test; removing the
  double-submit guards did NOT fail the double-click test (the disabled button already stopped it), so a hook test
  now submits twice in one tick, and that one fails without the ref guard; both restored.
  Verified in the browser against the real backend: ₹12,000 to a new recipient from a new account → On hold
  (score 45, focus on the result heading); ₹25,000 to another new recipient → Blocked with reference, balance
  unchanged; ₹60,000 top-up → field error (server text printed "₹50000.0", so the client now uses its own message);
  ₹500 top-up → new balance ₹36,999.50; dashboard: on hold ₹12,000.00, money out ₹1,500.50 (holds aren't spending).
  Not verified live: the unknown-outcome path (needs the backend to drop a response; unit-tested) and ACCOUNT_FROZEN.
- Step 6 check (why no automatic retry): answer given at the developer's request (the same key makes it safe for the
  money, but not for the person: silent retries stretch a stuck spinner to many seconds, and if the server is down the
  user waits without knowing; an explicit "Try again" keeps them in control and informed. Auto-retry suits reads.)
- Step 7 built (History): type filter as `aria-pressed` pills, Previous/Next paging, both kept in the URL (reload,
  back button and links show the same page; URL page 1-based, API 0-based), `keepPreviousData` so paging doesn't
  flash, empty states for "nothing yet" and "page past the end". Placeholder page removed. Server errors that belong to
  a field now move focus to it (found in the walkthrough). 4 new tests (33 frontend total). Mechanism check: keeping
  the page number when the filter changes failed the filter test; restored.
  Full walkthrough in the browser as a new user: register → empty dashboard → add ₹2,000.50 (typed with a comma) →
  send to self → "You can't send money to yourself." on the email field → send ₹250 "lunch" → Completed → dashboard
  balance ₹1,750.50, in ₹2,000.50, out ₹250.00, Food ₹250.00 → History (2 rows), Transfers filter (1 row, URL
  ?type=TRANSFER), back button → All.
  `DESIGN.md` written from the built screens with impeccable's document playbook (engine disabled, so no
  `.impeccable/design.json` sidecar). The North Star "The clear receipt" is Claude's proposal, not the developer's
  wording: the playbook asks the user for it, so it's open for the developer to rename.
  Milestone 8 (PLAN §14: full user flow in the browser) is code-complete. Knowledge checkpoint still owed (with 2-7).

## 2026-12-25: Milestone 9 (frontend: admin pages)
- Diagnostic answers given at the developer's request: (1) no optimistic update for approve/reject: an irreversible
  money action must show what the SERVER did; a row that vanishes then reappears after a 409 or network error leaves
  the admin believing a hold was resolved when it wasn't (fine for a "Like", wrong for money). (2) "Ledger healthy"
  is true only at the moment the check ran, and 4 passing checks prove consistency, not correctness (a wrong but
  balanced transfer passes); show the check time next to the verdict and keep "Run check again" explicit.
- Step 1 built: `AppShell` takes its links and an area label, so admins get the same frame ("Kosh Admin" + Overview,
  Review queue, Users, Transactions); placeholders removed. Overview: ledger health (verdict + India time it ran,
  each invariant with its plain-language promise and raw detail, "Run check again", a failed REQUEST is never shown
  as a failed ledger), fraud decision and review-outcome counts (missing map keys shown as 0), top rules as ranked
  bars. Health query: staleTime 0 and no refetch on window focus (a full scan on every tab switch is wasteful).
  6 new tests (39 frontend total), including the developer's step 4 practice task (admin → overview, user → their
  dashboard without any /api/admin request). Mechanism check: forcing the "passed" verdict failed the failed-check
  test; restored. Not verified in the browser yet: needs the developer to sign in as admin (password stays in .env).
- Step 1 verified in the browser (developer signed in as admin in the pane; the password stayed in .env). The first
  real run FAILED invariant 2 (BALANCE_EQUALS_ENTRIES) for accounts 7 (SYSTEM_FUNDING) and 119 (wallet of a
  `load-…` test user): balance columns −610,710.60 and 200.00, entry sums −610,810.60 and 300.00 (±₹100).
  Diagnosis (read-only SQL): top-up transaction 92 (₹100, 23 Dec 07:03:06.807 UTC) wrote correct entries, but both
  entries' balance_after repeat the previous balance and the balance columns never moved: a lost update between
  concurrent top-ups. Timing: 45 s before commit 4bd07c8 (concurrency tests + READ COMMITTED fix D23, "verified the
  tests fail without the row lock"), when tests still ran against the dev database. Most likely that run, i.e. old
  data from the pre-fix/break-check moment, not a live bug (circumstantial, not proven); TopUpConcurrencyTest covers
  the current code. Lesson: tests prove the code keeps the invariants; only a scan proves the DATA does (D21).
- Dev-database repair (developer's decision, 2026-12-25): in one transaction, locked accounts 7 and 119 and set each
  balance to the sum of its entries, guarded by the diagnosed old value (2 rows updated). Ledger entries untouched
  (append-only; the two wrong balance_after values stay as history). After: 0 drifted accounts; Overview re-run →
  All 4 checks passed. Fraud stats panel also matched today's activity (3 allowed, 1 held, 1 blocked).
- Step 1 check (where should the health check run): answer given at the developer's request (on a schedule, e.g.
  nightly plus after deploys, alerting an on-call engineer or finance ops, not only when someone opens the page; a
  full scan is O(all entries) and competes with live traffic, so run it on a replica or incrementally per day/account).
- Step 2 built (review queue): one card per hold (amount, sender → receiver, note, age and time to auto-refund,
  score with the thresholds, a table of every rule with points and detail: admin-only, D18). Approve… / Reject… open
  an inline confirmation that says exactly where the money goes; focus moves to "Yes" and Cancel returns it to the
  opener. The list changes only after the server answers (no optimistic removal), then every admin query refetches.
  No Idempotency-Key for resolve: the row lock + status check make it naturally idempotent (a repeat gets 409
  ALREADY_RESOLVED, D3), which the UI explains ("already resolved, so nothing changed"). RECEIVER_NOT_ACTIVE (D13)
  says only reject is possible; no answer says the outcome is unknown and retrying is safe. Ages use TanStack's
  dataUpdatedAt, not Date.now() during render (oxlint purity rule). `Button` now takes a ref (React 19 prop).
  6 new tests (45 frontend total). The cancel-focus test caught a real bug: focus was moved before React had
  rendered the opener again, so it fell to <body>; fixed by moving focus in an effect. Mechanism check: sending the
  request on the first click (no confirmation) failed 3 tests; restored.
  Verified live: the ₹12,000 hold from step 6 of M8 (score 45: New account 20 + Large, new recipient 25) approved
  through the UI → "Approved … Settlement KSH-f332…", queue empty; a second approve through the API → 409
  ALREADY_RESOLVED; Overview: Approved 1, SYSTEM_HOLD 0.00 = pending 0.00, all 4 checks passed. Not verified live:
  reject and RECEIVER_NOT_ACTIVE (no other hold / no frozen receiver yet; both unit-tested).
- Step 2 check (two admins approve the same hold): answer given at the developer's request. Both POSTs reach
  HoldReviewService.resolve; findByReferenceForUpdate takes the transfer row lock, so the first commits and the
  second waits, then reads status != PENDING_REVIEW and gets 409 ALREADY_RESOLVED. Admin 1 sees "Approved…"; admin 2
  sees "already resolved, so nothing changed" and a refreshed queue. The database row lock is the only lock needed:
  any frontend "lock" would protect one browser tab, never two admins on two machines.
- Step 3 built (Users): table of users newest first (name, email, joined, balance, wallet badge; admins show "Admin,
  no wallet" and no actions), paged. "Manage" opens one account panel below (focus moves to its heading): status,
  Freeze… / Unfreeze… behind an inline confirmation that names the consequence, and the status history ("Frozen by
  admin #37 (you)"). Freeze/unfreeze need no Idempotency-Key: a repeated freeze is a no-op with no audit row, so
  "no answer → trying again is safe". After success every admin query refetches (list, trail, overview).
  Audit rows show the admin's id only (the endpoint returns changedBy, not an email): a gap to note, not fixed.
  4 new tests (49 frontend total). Mechanism check: freezing on the first click (no confirmation) failed 3 tests;
  restored. Verified live: froze a new test receiver through the UI (trail shows the admin), then in the review queue
  "Yes, approve" on a ₹12,000 hold to that receiver → "can only be rejected" (RECEIVER_NOT_ACTIVE, D13, now verified
  live); Reject → "Rejected: ₹12,000.00 returned to …", queue empty; Overview: Approved 1, Rejected 1, all 4 checks
  passed. Test users step3-sender-*/step3-receiver-* now exist in the dev database; the receiver stays frozen.
- Step 3 check (frozen user still holds a valid JWT): answer given at the developer's request. The token only says
  who they are and their role; whether a wallet may move money is read from the database on every money request,
  under the wallet row lock (ACCOUNT_FROZEN 422). So their next send/add-money fails immediately, while reads still
  work until the token expires. No revocation needed for freezing; revocation would matter only for decisions
  taken from the token itself (the role), which is security finding #4 (accepted).
- Step 4 built (All transactions): every transaction newest first, with nothing hidden (incoming holds, blocked
  attempts, HOLD_RELEASE / HOLD_REFUND settlements), as a table: When, What (type, note, reference), From → to (one
  party per line; system accounts named "Funding (system)" / "Hold (system)"), Amount (no sign: it is a movement
  between two accounts), Status badge. Status filter and page in the URL like History (?status=BLOCKED&page=2; a new
  filter returns to page 1; an unknown status falls back to All and is never sent). The "coming soon" placeholder
  is gone. 3 new tests (52 frontend total). Mechanism check: keeping the page on a filter change failed the filter
  test; restored. Verified live: 107 transactions over 6 pages; Blocked filter → the one ₹25,000 blocked transfer,
  URL ?status=BLOCKED; back button → All; Next → ?page=2 with 20 rows. Fixed after looking at the render: emails
  broke mid-word in the narrow pane, so each party now has its own line.
- Step 4 check (OFFSET on a huge table): answer given at the developer's request. `LIMIT 20 OFFSET 9999980` makes MySQL
  walk and discard ~10 million index entries before returning 20, so each page costs O(offset); deep pages get slower
  linearly. Keyset paging (`WHERE id < :lastSeenId ORDER BY id DESC LIMIT 20`) seeks straight to the spot via the
  index, O(page size) at any depth, and never shows a row twice when new rows arrive. Cost: no "jump to page 4,000"
  and no exact "Page X of Y" without an extra COUNT; the URL carries a cursor, not a page number.
- Step 5 (milestone 9 close): admin UI security pass recorded in security-reviews.md (Low 2, Info 1; #8 clickjacking
  header deferred to milestone 10, #9 no step-up auth accepted, #10 audit email = practice task). Probes: user token on
  admin endpoints → 403; admin token on money endpoints → 403; system account freeze → 422; an HTML note renders as
  text in the admin table. Walkthrough by keyboard: Overview (all 4 checks passed) → Review queue → Users →
  Transactions, aria-current and focus ring correct. Found and fixed: every page was titled just "Kosh" (WCAG 2.4.2),
  so screen readers announced nothing on navigation; each page now renders its own <title> (React 19 hoists it), with a
  test and a browser check ("Users · Kosh admin"). DESIGN.md extended with the admin screens, the confirmation
  pattern, page titles and admin do's/don'ts. 52 frontend tests pass; build and lint clean.
  Milestone 9 code-complete: PLAN §14 "full admin flow in the browser" verified across steps 1–5.
  Test data added: step5-user-* / step5-recv-* (with the HTML-note transfer) in the dev database.

## 2026-12-25: Milestone 10 (Docker Compose, CI, README, simulation report)
- Diagnostic questions: answered at the developer's request.
  Q1: 100% detection on synthetic data is weak evidence because the scenarios and the rules come from the same
  author's assumptions (circular); real accuracy needs labelled real data. From an honest user's view, 80% detection
  with 2% false positives beats 100% with 30%: at a realistic fraud rate almost every flag in the second system lands
  on an honest person (held money, a 48 h wait), and reviewers drown in alerts.
  Q2: without readiness the backend starts first, its connection pool / Flyway fail to connect and Spring exits;
  `depends_on: [mysql]` only waits for the container to START. Fix: a MySQL healthcheck plus
  `depends_on: { mysql: { condition: service_healthy } }` (and a restart policy as a second line of defence).
- Step 1 built (fraud simulation): `FraudSimulationTest`, plain JUnit (no Spring context, no DB), real 7 rules,
  points and thresholds bound from the real application.yml with Spring Boot's Binder. 9 labelled scenarios, 4,200
  transfers, fixed seed 20261225 (a second test proves same seed → same contexts). Writes
  backend/target/fraud-simulation-report.md (copy in docs/fraud-simulation-report.md).
  Result of the run (not tuned): recall 67.4% (809/1200), false-positive rate 11.9% (358/3000).
  By scenario: takeover cash-out 100% flagged (202 blocked), new-account cash-out 93.3%, mule fan-out 76.3%,
  low-and-slow takeover 0% (designed to evade every rule: the rules' known blind spot). False positives come from
  big one-off purchases (99% held for review: LARGE_AMOUNT + NEW_RECIPIENT_LARGE = 60) and bill splitting (30.5%,
  FAN_OUT + HIGH_VELOCITY); everyday, new-user and night-owl payments 0%. At a 0.5% fraud base rate these rates
  would mean a precision of 2.8%. The overall rates depend on the scenario mix chosen; per-scenario rows are the
  meaningful numbers.
  Guards (set before the first run): takeover flagged ≥ 90%, everyday payments flagged ≤ 5%. Mechanism check:
  raising review-at/block-at to 80/90 in application.yml made the takeover guard fail; restored.
  Only the new test was run (2 tests pass); the full backend suite was not re-run (no main code changed).
- Step 1 check (gaming the simulation numbers): answer given at the developer's request. Adding many more everyday
  payments (0% flagged) and dropping the big-purchase and low-and-slow scenarios would improve both overall numbers
  without changing a rule. The README therefore states the mix and counts, the per-scenario table including the 0% and
  99% rows, that the data is synthetic and written alongside the rules, and the seed.
- Step 2 (Dockerfiles) BLOCKED by the machine: the C: drive is 100% full, so Docker Desktop's disk (still at
  C:\...\Docker\wsl\disk\docker_data.vhdx, 10.2 GB) went read-only and both image builds failed ("read-only file
  system"). The developer is freeing space and moving Docker's disk image to D:. backend/Dockerfile,
  frontend/Dockerfile, frontend/nginx.conf and the .dockerignore files are written but NOT built, tested or committed.
- Step 5 done early (README, while Docker is blocked): what Kosh demonstrates, a Mermaid architecture diagram, the
  transfer algorithm in 7 steps, 10 key decisions each with its cost, the 7 rules, the simulation results with how to
  read them, dev run instructions (verified earlier), Docker Compose marked "not yet verified", test commands and
  counts (last full backend run 93; frontend 52), security summary, limitations. Every factual claim checked against
  code/records; two corrections made before committing (two reviews, not three; Vite needs Node 20.19+/22.12+).

### 2026-12-26: milestone 10 steps 2 and 3 (Docker images + Compose)
- Built: `backend/Dockerfile` (JRE 21, non-root uid 10001, packages the host-built jar), `frontend/Dockerfile` +
  `nginx.conf` (unprivileged nginx, security headers, `/api` proxy, SPA fallback), `docker-compose.yml` (healthcheck-gated
  start, two DB users), `docker/mysql/init/01-users.sh`, `scripts/build.ps1`.
- Decision: build on the host, package in Docker (developer's choice). Cost: Java and Node needed on the building machine.
  Rejected: multi-stage build inside Docker; on this network a container downloaded about 12× slower and Maven timed out
  after 34 minutes.
- Machine incident: C: filled up during the first build and damaged Docker's disk image; Docker was reset on C:.
- Verified with throwaway secrets: images 572 MB (backend) and 90.7 MB (frontend); Flyway applied V1–V3 as the migrator;
  headers present; browser flow with no console errors; `kosh_app` denied `DROP TABLE`; login limit per real client IP.
- Not verified: CI (step 4), a cold run on a second machine.

### 2026-12-26: milestone 10 step 4 (GitHub Actions CI)
- Built: `.github/workflows/ci.yml` with three jobs: backend `sh mvnw -B verify` (Java 21, Maven cache), frontend
  `npm ci`, lint, test, build (Node 22), then an images job that builds both Docker images from the two jobs' outputs.
  Read-only permissions, no secrets, older runs on the same branch cancelled.
- Verified locally with the same commands: backend 95 tests, BUILD SUCCESS in 55 s; frontend lint clean, 52 tests,
  build OK, lockfile in sync. Action versions are the latest releases on 2026-12-26.
- Not verified: the workflow on GitHub itself (needs a push; the developer decides when).
- 2026-12-26, first CI run failed (backend job): tests read JWT_SECRET and ADMIN_* from the developer's `.env`, which CI
  does not have. Reproduced locally by running the suite from a copy with no `.env` nearby. Fix: fixed fake test values
  in the surefire `systemPropertyVariables`, so tests never use real secrets. Verified: 95/95 pass both without `.env`
  and in the real repo. Lesson: "passes on my machine" hid a dependency on a local file.
