# Surface brief: Kosh user app (milestone 8)

Written by hand: the impeccable engine is disabled in this project (CLAUDE.md), so no concept-seed roll or surface-brief
script ran.

- **Scope:** login, register, dashboard, send money, add money, history (`frontend/`).
- **Mode:** Operate.
- **Audience and job:** reviewers of a portfolio project trying the core flows in a few minutes on a laptop
  (PRODUCT.md › Users).
- **Proof:** every money action ends in an unmistakable outcome (Completed / On hold / Blocked / error) with a reference.
- **Constraints:** WCAG 2.2 AA; calm, plain voice; no fraud internals for users; Idempotency-Key per intent, submit
  disabled in flight.
- **Open decisions:** phone layouts, dark mode and lakh grouping were not required.

## Direction contract

**THESIS:** Kosh looks like the trustworthy fintech standard, executed at Wise's level of clarity: what it refuses is
the half-finished demo look (uneven spacing, vague statuses, decorative charts, amounts that wobble in width).

**OWN-WORLD:** Cool grey canvas, white cards with one soft shadow, near-black ink, a single indigo accent for primary
actions, selection and focus only. Status has its own fixed vocabulary: green Completed, amber On hold, red Blocked,
always a word plus colour. System sans in one family, tabular figures for every amount.

**STORY:** The reviewer signs in, sees the balance and what is on hold, adds money, sends money, and immediately reads
whether it completed, is on hold (and what happens next), or was blocked, with its reference. History confirms it.

**FIRST VIEWPORT:** Top bar with the Kosh name, navigation (Dashboard, Send, Add money, History) and sign-out. Dashboard:
balance card with the on-hold amount beside it and the two primary actions (Send, Add money), then the 30-day money in
vs out chart and spending by category side by side, then the 5 most recent transactions.

**FORM:** The category standard (the user took the standing exit, "The usual"); quality bar Wise.
seed: none (pinned) — user's choice: "The usual" ("The standard fintech look: white cards with soft shadows, one indigo
accent, rounded corners, a big balance card.")

**FINISH:** "unreviewed and undocumented is unfinished; this build ends with the finish review, the verdict, DESIGN.md, and every shipping raster carrying its provenance"
