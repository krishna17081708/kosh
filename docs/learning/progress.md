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
- Checkpoint: pending.
