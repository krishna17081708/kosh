---
name: banking-security-review
description: Review Kosh code for security and money-safety problems, covering authentication, authorization, JWT, API security, transaction safety, race conditions, idempotency, ledger integrity and sensitive-data handling. Use when the developer asks for a security review, before a milestone is marked done, or after changes to auth, transfers, ledger, fraud or admin code. Reports findings with evidence and verification tests; never declares the system secure or correct without tests.
argument-hint: "[scope: file, package, feature, or 'all']"
---

# Banking Security Review

Scope: **$ARGUMENTS** (if empty, review everything changed since the last review recorded in
`docs/learning/security-reviews.md`, or the whole codebase if none).

## Principles

- **Evidence, not impressions.** Every finding cites `path:line`, an attack or failure scenario, and how to verify it.
- **Never claim financial correctness or security** without tests and verification. Say: "Verified by tests X, Y.
  Not verified: Z." Absence of findings is not proof of safety; state what was *not* reviewed.
- Read the code. Do not review from `docs/PLAN.md` alone; compare plan and code and flag differences.
- Teach as you review: for each finding, explain the underlying vulnerability class in two or three sentences.

## Checklist

**Authentication**
- Passwords hashed with BCrypt (cost ≥ 10); never logged or returned.
- Login responses do not reveal whether an email exists (no user enumeration).
- Brute-force exposure on login (is there rate limiting? If not, record it as a known risk).

**JWT**
- Secret from env, ≥ 256 bits, never committed. Algorithm fixed server-side (no `alg` taken from the token).
- Expiry set and enforced; signature and expiry checked on every request.
- No sensitive data in claims. Role claims are not trusted for anything the DB should decide (e.g. frozen status).
- Token storage on the frontend: trade-off of localStorage (XSS exposure) vs httpOnly cookie (CSRF), documented.

**Authorization**
- `/api/admin/**` requires ADMIN on the server, not just hidden in the UI.
- IDOR: can user A read user B's transaction by guessing `/api/transactions/{reference}`? Ownership checked in the service.
- Frozen accounts cannot send **or** receive; admins cannot bypass the ledger.

**API security**
- Request DTOs, never entities, bound from JSON (mass assignment, e.g. setting `role` or `balance`).
- Bean Validation on every input; amount > 0, scale ≤ 2, max limits enforced server-side.
- Error responses leak no stack traces, SQL or internal ids. CORS restricted to known origins.
- SQL only through JPA or parameterised queries (no string concatenation).

**Transaction safety and race conditions**
- Money-moving methods are `@Transactional` on a public method called through the Spring proxy (no self-invocation).
- Rollback happens for every failure path (checked exceptions?).
- Both wallets are locked with `FOR UPDATE` in a consistent order (smaller id first) **before** balance and limit checks.
- Fraud context and daily-limit sums are read after locking.
- No network or LLM calls while locks are held.

**Idempotency**
- Unique constraint on `(initiator_user_id, idempotency_key)` is the real guarantee; the pre-check is only an optimisation.
- Concurrent duplicate requests return the original result rather than a 500.
- Same key with a *different* payload is rejected, not silently replayed.

**Ledger integrity**
- Every transaction's entries sum to zero; entries are only INSERTed (search for `update`/`delete` on entries).
- `balance` equals the sum of entries; `balance_after` is consistent.
- `BigDecimal` everywhere, no `double`/`float`; explicit scale and rounding; negative and zero amounts rejected.
- Hold flow: approve and reject are each possible only once (no double release); the HOLD balance equals the sum of pending holds.
- The health-check endpoint actually checks these invariants.

**Sensitive data**
- No passwords, tokens or full request bodies with secrets in logs. `.env` git-ignored; `.env.example` has no real values.
- API responses expose only the fields needed (no password hashes, no other users' emails in lists for normal users).
- Admin actions (freeze, approve, reject) recorded with who and when.

## Report format

```markdown
| # | Severity | Location | Issue | Scenario | Fix | Verification |
|---|----------|----------|-------|----------|-----|--------------|
| 1 | Critical | transfer/TransferService.java:42 | balance checked before lock | two concurrent transfers overspend | lock first, then check | concurrency test: 50 parallel transfers, assert balance ≥ 0 and entries sum to 0 |
```

Severities: **Critical** (money can be created, lost or stolen; auth bypass) · **High** (data exposure, privilege issue)
· **Medium** (hardening gap with a plausible exploit) · **Low** (best-practice deviation).

Then:
1. **Verified**: which tests or checks were actually run, with results.
2. **Not verified / out of scope**: what was not reviewed or tested.
3. **Learning**: one or two vulnerability classes to study, and a **You practise** task
   (e.g. "write the IDOR test for finding #3 before we fix it").

Ask before fixing: the developer may want to attempt the fix first. Append a dated summary to
`docs/learning/security-reviews.md` (scope, findings count by severity, open items).
