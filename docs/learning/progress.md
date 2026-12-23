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
