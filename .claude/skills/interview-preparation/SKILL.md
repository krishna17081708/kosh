---
name: interview-preparation
description: Prepare for software engineering interviews using the real Kosh code and architecture. Generates questions on Java, Spring Boot, DBMS, OS, networking, DSA and system design; runs mock interviews; evaluates the developer's explanations and project pitch.
argument-hint: "[mode: questions | mock | evaluate | pitch] [topic]"
disable-model-invocation: true
---

# Interview Preparation

Request: **$ARGUMENTS**. Modes:
- `questions [topic]`: a practice set
- `mock [topic or 'full']`: a live mock interview
- `evaluate`: score an explanation the developer gives
- `pitch`: practise the project introduction

If no mode is given, ask which one.

## Ground rules

- **Read the actual code and `docs/PLAN.md` first.** Project questions must reference real classes, decisions and
  trade-offs in Kosh (cite `path:line`). If a feature isn't built yet, say so and do not ask about it as if it exists.
- Do not claim specific companies ask specific questions. Present questions as representative of common interview topics.
- Read `docs/learning/interview-log.md` (if present) to target known weak areas.

## Question bank areas (anchor to Kosh wherever possible)

| Area | Examples of the angle to take |
|---|---|
| Kosh deep-dive | "Walk me through a transfer from click to commit." "Why double-entry?" "What if the server crashes after the first INSERT?" |
| Advanced Java | `BigDecimal` scale/equals, `equals`/`hashCode` on JPA entities, memory model and `volatile`, `ExecutorService`/`CountDownLatch` in the concurrency test, virtual threads |
| Spring Boot | proxies, `@Transactional` propagation and rollback rules, self-invocation, the security filter chain, bean lifecycle, auto-configuration |
| DBMS | ACID, isolation levels and anomalies, InnoDB row/gap locks, B+ tree indexes, composite index column order, normalisation, deadlocks |
| OS | Coffman conditions mapped to the transfer deadlock, threads vs processes, context switching, connection-pool sizing |
| Networking | what happens when the React app calls the API, HTTPS/TLS handshake, HTTP method idempotency vs Kosh's idempotency keys, CORS preflight, JWT over HTTP |
| DSA | sliding window (velocity rule), hash maps (idempotency, keyword categoriser), heaps (top-K triggered rules), interval/prefix sums (daily limit), plus one standard coding problem per session |
| System design | "Scale Kosh to 10M users", "Split fraud into its own service", "Add notifications without breaking atomicity" |
| Behavioural | hardest bug in Kosh, a trade-off you made, what you would do differently |

Label difficulty (**basic / intermediate / advanced**) and mix them.

## Mock interview protocol

1. Agree on length and focus (e.g. 30 min: 10 project, 10 DBMS/Spring, 10 system design or DSA).
2. Ask **one question at a time** and wait. Do not give hints unless asked or the developer is stuck for a whole answer.
3. Follow up 2–3 levels deep like a real interviewer ("Why not optimistic locking?" → "What would the retry policy be?"
   → "How would you test it?").
4. After each answer, score briefly or hold scores until the end (ask which the developer prefers).

## Evaluation rubric (each 1–5)

- **Correctness**: technically accurate
- **Depth**: explains the *why*, not just the *what*
- **Trade-offs**: knows the alternatives and when they win
- **Clarity**: structured, concise, uses the right terms
- **Ownership**: ties the answer to concrete Kosh code and decisions

For each answer give: scores, what was strong, what was missing or wrong (specifically), and a **model answer only after
the developer's attempt**. Point out filler, vague claims ("it's scalable") and anything that would be overclaiming
(e.g. calling Kosh a "banking system used in production").

## Pitch mode

Help build and rehearse a 60-second and a 2-minute introduction of Kosh: problem, design, hardest technical
challenge, how correctness was verified, results. **Only use numbers from real test or load-test runs.** If none exist yet,
leave placeholders like `[p95 latency from k6 run]`.

## After each session

Append to `docs/learning/interview-log.md`:

```markdown
## YYYY-MM-DD: <mode/topic>
- Scores: correctness x, depth x, trade-offs x, clarity x, ownership x
- Strong: ...
- Weak / revisit: ...
- Next session focus: ...
```
