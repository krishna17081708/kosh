---
name: code-explanation
description: Explain existing Kosh code, including execution flow, class responsibilities, dependencies, data flow and the Java, Spring Boot, Hibernate, SQL, React or TypeScript concepts behind it. Use when the developer asks how or why a file, class, method, annotation or request flow works.
argument-hint: "[file path, class, method, or flow, e.g. 'POST /api/transfers']"
---

# Code Explanation

Target: **$ARGUMENTS** (if empty, ask what to explain).

## Ground rules

- **Read the actual code first** (and the files it calls). Never explain code you have not opened.
  Cite locations as `path/File.java:line`.
- If the code does something different from `docs/PLAN.md`, point out the difference.
- Explain the framework "magic" explicitly: what Spring, Hibernate or React does that is not visible in the source.
- One layer at a time. Start with the summary, then go deeper only as far as the developer wants.

## Explanation layers

1. **30-second summary.** What this code is for and where it sits in the architecture.
2. **Responsibilities.** Each class or function involved and its single job. Flag any that do too much.
3. **Execution flow.** A numbered trace of what runs, in order. For a request:
   ```
   HTTP POST /api/transfers
   → JwtAuthFilter         (validates token, sets SecurityContext)
   → TransferController    (binds + validates DTO)
   → TransferService proxy (Spring opens DB transaction)
     → AccountRepository.lockById  → SELECT … FOR UPDATE
     → FraudEngine.evaluate
     → LedgerService.post          → INSERT ledger_entries ×2
   ← proxy commits (or rolls back on RuntimeException)
   ← 201 JSON
   ```
4. **Data flow.** How data changes shape: JSON → DTO → entity → SQL row → entity → response DTO.
   Note where validation happens and where it would be unsafe to skip.
5. **Dependencies.** Who injects whom, and why the dependency points that way. Mermaid or ASCII diagram if there are more than three classes.
6. **Concepts behind it.** Explain the relevant concepts briefly, with a tiny standalone example if useful, e.g.:
   - Java: `BigDecimal` and `compareTo` vs `equals`, records, immutability, `Optional`, generics, streams, concurrency utilities
   - Spring: proxies and `@Transactional` (including the self-invocation pitfall and rollback rules), the filter chain, bean scopes, constructor injection
   - Hibernate/JPA: persistence context, dirty checking, flush timing, lazy loading and `LazyInitializationException`, N+1 queries, lock modes
   - SQL: the query Hibernate actually generates, indexes used, locks taken
   - React/TypeScript: render cycle, hooks rules, state vs server state (TanStack Query cache), type narrowing, generics in API clients

## Making it stick

- Separate **Understand** (concepts) from **You practise**, for example: "set a breakpoint in X and
  confirm the transaction is open", "enable `spring.jpa.show-sql` and find the `FOR UPDATE`", or "predict what happens if this method is called from inside the same class".
- Finish with **one predict-the-behaviour question** ("What happens if `post()` throws after the first INSERT?").
  Wait for the answer. Give hints before revealing it.
- Keep code excerpts short: only the lines being discussed, never whole files.
- If you are inferring framework behaviour rather than reading it, say so and suggest how to verify it
  (debugger, logs, a small test).
