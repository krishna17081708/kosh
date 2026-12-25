# Kosh security reviews

## 2026-12-25: Milestone 7, review of milestones 2–6 (backend)

**Scope:** auth and JWT (`auth/`, `config/SecurityConfig`, `config/JwtAuthFilter`, `config/AdminSeeder`), request
DTOs and error handling (`common/`), transfers and top-up (`transfer/`, `wallet/`), ledger (`ledger/`), fraud and holds
(`fraud/`), admin endpoints (`admin/`, `account/AccountAdminService`), `.gitignore` and `.env.example`.
Reviewed at commit `9eda810`.

**Findings:** Critical 0 · High 0 · Medium 2 · Low 5.

| # | Severity | Location | Issue | Scenario | Fix | Verification |
|---|----------|----------|-------|----------|-----|--------------|
| 1 | Medium | `auth/AuthService.java` `login` (no limiter anywhere) | No rate limit or lockout on login | Online password guessing against one email, or a list of common passwords against many emails | Per-IP and per-email limit (e.g. Bucket4j, or a small in-memory token bucket), 429 when exceeded | Test: 11 failed logins in a minute → 429; a correct login from another IP still works |
| 2 | Medium | `account/AccountAdminService.java:28` | Freeze/unfreeze records no actor or time | A rogue or compromised admin freezes a wallet; nobody can tell who did it | New Flyway migration: `account_status_changes(account_id, new_status, admin_id, at)`; insert in the same transaction | Test: freeze → one audit row with the admin's id; unfreeze → second row |
| 3 | Low | DB grants (no code) | Ledger is append-only by convention only: the app's DB user may `UPDATE`/`DELETE ledger_entries` | A bug or SQL injection elsewhere could rewrite history; invariant 2 catches balance drift but not an edit that changes entry and balance together | `REVOKE UPDATE, DELETE ON ledger_entries FROM kosh` (or a `BEFORE UPDATE/DELETE` trigger that signals an error) | Integration test: native `UPDATE ledger_entries` fails |
| 4 | Low | `config/JwtAuthFilter.java` (role from claims) | Stateless JWT: no revocation for 1 h; role read from the token | An admin's token stays valid for up to 1 h (+60 s Nimbus clock skew) after a compromise | Accepted for now (D-level trade-off). Option: short expiry + refresh tokens, or a `token_version` column checked per request | Documented; no test |
| 5 | Low | `src/test/.../JwtServiceTest.java` | No permanent tests for `alg:none` and a token signed with another key | A future decoder change could silently accept forged tokens | Add both cases (probe code below) | Probe run this review: both → 401 |
| 6 | Low | `.gitignore` | `hs_err_pid*.log` (JVM crash dumps) not ignored | A crash dump (memory and environment details) gets committed with `git add .` | Add `hs_err_pid*.log`, delete the two local files | `git status` clean after the change |
| 7 | Low | `config/SecurityConfig.java` | No CORS configuration yet | Not exploitable now (browsers block cross-origin by default); milestone 8 needs it | Allow only the frontend origin from config; never `*` with credentials | MockMvc preflight test from an unknown origin → no `Access-Control-Allow-Origin` |

**Accepted risks (already decided, not counted as findings):** email enumeration via `USER_NOT_FOUND` on transfers and
`EMAIL_TAKEN` on register (D20); failed business checks don't count toward HIGH_VELOCITY (D8); more than 100 due holds
wait one more job interval.

**Verified (this review):**
- Throwaway probe test, run once then deleted: `alg:none` admin token → 401; HS256 token signed with a different
  32-byte key → 401; login with 73-byte and 10,000-char passwords → 401 `INVALID_CREDENTIALS` (no 500, no detail).
- Code read: BCrypt (strength 10); dummy hash equalises login timing; same 401 for unknown email and wrong password;
  JWT secret ≥ 32 bytes enforced at startup, HS256 fixed server-side, issuer checked; DTOs only (no entity binding);
  amounts `@DecimalMin("1.00") @Digits(fraction = 2)` and `setScale(2, UNNECESSARY)`; no `double`/`float` for money;
  ledger entries only `save`d in `LedgerService`, entity has no setters; `ApiException` is unchecked (rollback);
  wallets locked in global order before balance, limit and fraud reads; idempotency backed by the UNIQUE constraint;
  hold resolution locks the transaction row (409 on second resolve); `/api/admin/**` is ADMIN-only in the filter chain;
  500s return a generic body; `.env` ignored and untracked; `.env.example` has only placeholders.
- Existing tests (89, all passing at `9eda810`) cover concurrency, idempotency, holds, freezing and the 4 invariants.

**Not verified / out of scope:**
- Frontend (token storage, XSS), deployment (TLS, DB user grants as actually configured), dependency CVEs.
- BCrypt truncation on login: a password longer than 72 bytes that starts with a real 72-byte password (not tested).
- Load or DoS behaviour (very large JSON bodies, slow requests).
- No penetration testing; absence of further findings is not proof of safety.

**Open items:** findings 3, 5, 6 and 7 deferred by the developer (2026-12-25); #4 accepted.
Revisit: #7 (CORS) when milestone 8 starts, unless the frontend uses the Vite dev proxy (same origin, no CORS);
#5 is also the developer's practice task; #6 before any `git add .`; #3 with the Docker Compose setup (milestone 10).

**Fixed:**
- #2 (2026-12-25): migration `V3__create_account_status_changes.sql` (append-only table, `CHECK old_status <> new_status`,
  FK to the admin user), `AccountStatusChange` entity (all columns `updatable = false`, no setters), written by
  `AccountAdminService.setFrozen(id, frozen, adminId)` in the same transaction as the status change; the admin id comes
  from the verified JWT. Only real changes are recorded (a repeated freeze adds no row). Read via
  `GET /api/admin/accounts/{id}/status-changes`, newest first. Test `FreezeTest.everyStatusChangeIsAuditedWithTheAdminWhoMadeIt`;
  verified by removing the audit write (test failed: expected 2 but was 0) and restoring it.
  Not tested: that a status change rolled back by a later failure leaves no audit row (same transaction, by design).
- #1 (2026-12-25): `LoginRateLimiter` (in memory, fixed windows, `ConcurrentHashMap.compute` per key) counts FAILED
  logins per (email + IP) and per IP; limits in `kosh.auth.login-limit` (5 / 20 per 15 min). Checked before BCrypt,
  so a refused attempt costs no hashing; 429 `TOO_MANY_ATTEMPTS`; a success clears the (email + IP) count. Client IP
  is `getRemoteAddr()`, never `X-Forwarded-For` (client-controlled). Test `LoginRateLimitTest` (lock after 5, owner on
  another IP unaffected, window expiry, success resets, IP spraying stopped after 20); verified by disabling the check
  (2 of 3 tests failed) and restoring it.
  Known limits: counts reset on restart and are per instance; a distributed attack on one email (many IPs) is not
  stopped; no `Retry-After` header.
