# Product

<!-- impeccable:product-schema 1 -->

## Platform

web

## Users

Primary: people reviewing Kosh as a student portfolio project (interviewers, recruiters, faculty). They open the
running app for a few minutes, usually on a laptop, and try the main flows themselves: register, add money, send money,
see a transfer completed, held or blocked, and (as admin) review the fraud queue and ledger health. Their job is to
judge whether the money-safety and fraud features are real and well engineered.

Secondary (role-play): simulated wallet users doing everyday tasks (check balance, send money with a note, look up a
past transaction), and one administrator who reviews held transfers and freezes accounts.

## Product Purpose

Kosh is a simulated digital wallet built on a double-entry ledger with rule-based fraud detection. It shows that money
is never created, lost or duplicated, even under concurrent requests, retries and crashes, and that suspicious
transfers are scored, held or blocked with the reasons recorded for admins. Success: a reviewer completes the core
flows without help and comes away understanding what makes the money handling safe.

## Positioning

Not a bank and not a payment app: no real money, no KYC, no payment network. What makes Kosh different from a typical
CRUD wallet demo is underneath the screens: an append-only ledger whose entries always sum to zero, a global lock
order and idempotency keys that make transfers safe under concurrency, and a fraud engine whose decisions (complete,
hold for review, block) change what happens to the money.

## Operating Context

Run locally (Vite dev server at localhost:5173, Spring Boot API at localhost:8081; Docker Compose planned), opened in a
desktop browser during a demo or review. Users act on their own wallet; the admin works through a review queue. Every
transfer ends in one of three outcomes the UI must make unmistakable: Completed, On hold (under review), Blocked.

## Capabilities and Constraints

- User: register and log in; wallet balance in Indian rupees (₹); add money (simulated top-up, ₹50,000 per top-up,
  ₹1,00,000 per day); send money by email with an optional note (limits per transfer and per day, no self-transfer);
  transaction history with type filter and pagination; dashboard with balance, money in vs out, spending categories
  and recent activity.
- Admin (no wallet): users list with freeze/unfreeze, all transactions, fraud review queue with approve/reject, fraud
  stats, ledger health (4 invariants), audit trail of account freezes.
- Terminology: transfer, top-up ("Add money"), hold / on hold, completed, blocked, rejected, reference (KSH-…).
- Users never see fraud scores or rule names; a blocked transfer shows a generic message and its reference (D18). A
  recipient's status is never revealed (D20). A receiver doesn't see a held transfer until it is approved (D14).
- Every send carries an Idempotency-Key reused on retry; submit is disabled while a request is in flight.
- Money is exact: amounts have at most 2 decimals and are rejected, never rounded.
- Undecided: phone-width layouts, dark mode, and lakh-style grouping (₹1,00,000) in the UI were not required.

## Brand Commitments

Name: Kosh (the repository folder is still called `fincore`, the former name). Voice: calm and plain. Short, factual
sentences, no jokes, no exclamation marks, like a careful bank: "Transfer on hold for review", not "Nice! Your money is
on its way". Internal engineering terms (ledger entries, idempotency, fraud score) stay out of user screens.

Visual preference (chosen 2026-12-25): the familiar fintech standard, played straight and at full craft: light
surfaces, one indigo accent, card-based layout, standard controls. Quality bar: Wise (clarity of amounts and transfer
statuses). Convention is the commitment; no themed or novelty look.

## Evidence on Hand

The working backend API (docs/PLAN.md §9) and its 93 passing tests. No logo, illustrations, testimonials, user research
or real usage data exist; none should be invented.

## Product Principles

1. The outcome of every money action is unmistakable: completed, on hold, blocked or failed, with a reference.
2. Trust comes from precision: exact amounts, consistent statuses, nothing that looks approximate or decorative.
3. Safe by default: no double submits, no hidden retries that could move money twice.
4. Users see what concerns them; fraud internals and other users' details stay with admins.
5. A reviewer should understand each screen within seconds, without explanation.

## Accessibility & Inclusion

WCAG 2.2 AA: text and UI contrast, full keyboard use with visible focus, labelled form controls, errors announced to
screen readers, and status never conveyed by colour alone.
