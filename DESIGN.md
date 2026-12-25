---
name: Kosh
description: A simulated wallet whose every money action ends in an unmistakable outcome.
colors:
  canvas: "#f4f5f7"
  surface: "#ffffff"
  line: "#e5e7eb"
  control-border: "#858b96"
  ink: "#111827"
  muted-ink: "#4b5563"
  indigo-action: "#4338ca"
  indigo-action-deep: "#3730a3"
  indigo-tint: "#eef2ff"
  completed-green: "#166534"
  completed-tint: "#dcfce7"
  hold-amber: "#92400e"
  hold-tint: "#fef3c7"
  blocked-red: "#991b1b"
  blocked-tint: "#fee2e2"
  refunded-grey: "#374151"
  refunded-tint: "#f3f4f6"
  series-in-blue: "#257de0"
  series-out-orange: "#f47230"
typography:
  hero-figure:
    fontFamily: "system-ui, Segoe UI, Roboto, Helvetica Neue, Arial, sans-serif"
    fontSize: "3rem"
    fontWeight: 600
    letterSpacing: "-0.025em"
  page-title:
    fontFamily: "system-ui, Segoe UI, Roboto, Helvetica Neue, Arial, sans-serif"
    fontSize: "1.5rem"
    fontWeight: 600
  card-title:
    fontFamily: "system-ui, Segoe UI, Roboto, Helvetica Neue, Arial, sans-serif"
    fontSize: "1rem"
    fontWeight: 600
  body:
    fontFamily: "system-ui, Segoe UI, Roboto, Helvetica Neue, Arial, sans-serif"
    fontSize: "1rem"
    fontWeight: 400
  label:
    fontFamily: "system-ui, Segoe UI, Roboto, Helvetica Neue, Arial, sans-serif"
    fontSize: "0.875rem"
    fontWeight: 500
  amount:
    fontFamily: "system-ui, Segoe UI, Roboto, Helvetica Neue, Arial, sans-serif"
    fontSize: "1rem"
    fontWeight: 500
    fontFeature: "tnum"
rounded:
  control: "8px"
  card: "12px"
  pill: "9999px"
spacing:
  field-gap: "16px"
  card-padding: "24px"
  section-gap: "24px"
components:
  button-primary:
    backgroundColor: "{colors.indigo-action}"
    textColor: "{colors.surface}"
    rounded: "{rounded.control}"
    padding: "8px 16px"
  button-primary-hover:
    backgroundColor: "{colors.indigo-action-deep}"
  button-secondary:
    backgroundColor: "{colors.surface}"
    textColor: "{colors.ink}"
    rounded: "{rounded.control}"
    padding: "8px 16px"
  input:
    backgroundColor: "{colors.surface}"
    textColor: "{colors.ink}"
    rounded: "{rounded.control}"
    padding: "8px 12px"
  card:
    backgroundColor: "{colors.surface}"
    rounded: "{rounded.card}"
    padding: "24px"
  status-badge:
    rounded: "{rounded.pill}"
    padding: "2px 10px"
  nav-link-current:
    backgroundColor: "{colors.indigo-tint}"
    textColor: "{colors.indigo-action}"
    rounded: "{rounded.control}"
---

# Design System: Kosh

Documented from the built user screens at the end of milestone 8 (login, register, dashboard, send money, add money,
history), and extended with the admin screens at the end of milestone 9 (overview, review queue, users, all transactions). Product facts, users and voice live in `PRODUCT.md`; this file only describes how the screens look and behave.
Written by hand: the impeccable engine is disabled in this project, so no `.impeccable/design.json` sidecar was generated.

## Overview

**Creative North Star: "The clear receipt"** (proposed by Claude from the developer's choices, "The usual" look at Wise's
level of clarity; rename it if it doesn't fit.)

Every screen is judged by one question: after this action, does the person know exactly where their money is? Kosh uses
the familiar fintech standard on purpose, so nothing about the layout needs learning, and spends its care on precision:
amounts that never wobble in width, statuses that are words before they are colours, and outcomes that say what happens
next. It rejects the half-finished demo look: uneven spacing, vague statuses, decorative charts.

**Key Characteristics:**
- A cool grey canvas behind white cards with one soft shadow.
- One indigo accent, only for actions, the current page and keyboard focus.
- A fixed four-word status vocabulary, each with its own colour pair.
- Charts only where a comparison is the point, always with a non-colour way to read them.

## Colors

A quiet neutral base, one action colour, and status colours that only ever describe a transaction's state.

### Primary
- **Indigo Action** (#4338ca): primary buttons, the current navigation item, links, the focus ring, selection. 7.9:1 on
  white. Hover deepens to **Indigo Action Deep** (#3730a3); the current nav item sits on **Indigo Tint** (#eef2ff).

### Neutral
- **Canvas** (#f4f5f7): the page behind cards.
- **Surface** (#ffffff): cards, inputs, the header.
- **Ink** (#111827): headings, amounts, body text (17.7:1 on white).
- **Muted Ink** (#4b5563): labels, hints, secondary lines (7.6:1 on white, 6.9:1 on canvas). There is no lighter text grey.
- **Control Border** (#858b96): input and secondary-button borders (3.4:1 on white, 3.1:1 on canvas).
- **Line** (#e5e7eb): dividers and chart gridlines only; never a component boundary.

### Status (text on its own tint, 6.4–6.8:1)
- **Completed Green** (#166534 on #dcfce7), **Hold Amber** (#92400e on #fef3c7), **Blocked Red** (#991b1b on #fee2e2),
  **Refunded Grey** (#374151 on #f3f4f6).
- Admin screens reuse the same pairs for other states, always with their own word: a ledger check is **Passed** (green)
  or **Failed** (red); a wallet is **Active** (green) or **Frozen** (red); a hold's fraud score sits on Hold Amber.

### Chart series
- **Money-in Blue** (#257de0) and **Money-out Orange** (#f47230), the dataviz reference slots 1–2 (validated: CVD ΔE
  26.6, normal-vision ΔE 35.2). The orange is 2.88:1 on white, so the chart ships a legend and a table view.

### Named Rules
**The One Accent Rule.** Indigo means "you can act here" or "you are here". It never decorates.
**The Word First Rule.** A status is the word (Completed, On hold, Blocked, Refunded); the colour only repeats it.
**The Marks Not Text Rule.** Series colours fill bars and swatches; every label and value stays in Ink or Muted Ink.

## Typography

**Font:** the system sans (`system-ui`, Segoe UI, Roboto…), one family for everything, so amounts, labels and headings
read as one voice and nothing has to download.

### Hierarchy
- **Hero figure** (600, 3rem, tracking −0.025em, proportional figures): the balance, once per view.
- **Page title** (600, 1.5rem): one `h1` per page; after a money action the result title becomes the `h1`.
- **Card title** (600, 1rem) with an optional Muted Ink subtitle at 0.875rem ("Last 30 days").
- **Body** (400, 1rem): sentences in results and empty states.
- **Label** (500, 0.875rem): field labels, buttons, navigation.
- **Amount** (500, tabular figures): every amount in a list or table, so digits line up in columns.

## Layout

Content sits in a centred column up to 64rem wide with 16px side padding. Pages stack sections 24px apart; forms are a
single column up to 28rem with 16px between fields. Cards use 24px padding. The dashboard places the in/out chart and
the category bars side by side from 1024px (3:2), stacked below that. Below 768px the header's navigation moves to its
own row. Dates and times are shown in India time.

## Elevation & Depth

Depth comes from one ambient shadow on white cards over the grey canvas; nothing else floats except the chart tooltip.

**Shadow Vocabulary:**
- `0 1px 2px rgb(17 24 39 / 0.06), 0 4px 12px rgb(17 24 39 / 0.06)`: cards, the header, the chart tooltip.

**The Shadow Or Border Rule.** A card has the shadow and no border; a control has a border and no shadow. Never both.

## Shapes

Controls (buttons, inputs, nav items) use 8px corners; cards use 12px; status badges and history filters are pills.
Chart bars are square at the baseline and rounded (4px) only at the data end.

## Components

### Buttons
Plain and certain. Primary: Indigo Action fill, white label, 8px corners, 8px × 16px padding; hover deepens. Secondary:
white with a Control Border outline; hover tints grey. While a request is in flight the button is disabled, shows its
progress text ("Sending…", "Adding…") and sets `aria-busy`. A navigation link that looks like a button stays a link.

### Inputs
Label above, optional Muted Ink hint, then the field. An error turns the border Blocked Red, sets `aria-invalid`, and
reads the message through `aria-describedby`; focus moves to the first problem, whether the browser or the server found
it. After an unknown outcome the fields become read-only until "Try again" gets an answer.

### Status badge (signature)
A pill with the status word in its status colour on its tint, 0.75rem medium. Used in lists and on results.

### Result panel (signature)
The answer to a money action: the outcome as the page heading (it takes focus), its badge, one or two sentences saying
where the money is and what happens next, the reference, and two actions ("Send another", "Go to dashboard").

### Cards and states
Each data card owns its loading ("Loading…" at roughly the final height), empty (a sentence plus the next action) and
error (an alert plus "Try again") states, so one failure never blanks the page.

### Navigation
A white header: the Kosh name in Indigo, four links, the user's name and "Sign out". The current page has an Indigo Tint
background and `aria-current="page"`. A "Skip to content" link appears on first Tab.

### Charts
Money in and out: diverging columns on one shared scale, hover and arrow-key readouts, a legend with exact totals, and
"Show as table". Spending by category: ranked horizontal bars in one hue with the amount at each bar's end.

### History filters and paging
Pill toggle buttons with `aria-pressed` ("All", "Transfers", "Added money"); filter and page live in the URL. Paging is
Previous / Next with "Page X of Y · N transactions".

### Page titles
Every page sets its own `<title>` ("History · Kosh", "Users · Kosh admin"), so browser tabs and screen readers name the
page after each navigation (WCAG 2.4.2).

## Admin screens

Same tokens, components and voice as the user screens; only the density changes. Admins compare many rows, so lists
become tables, and every admin page shows the full detail a user never sees (scores, rules, settlements, D18).

- **Header:** the Kosh name followed by a Muted Ink "Admin" label, and four links: Overview, Review queue, Users,
  Transactions. Admins never see user pages, and users never see admin pages (the server enforces both, the UI follows).
- **Overview:** the ledger health card comes first, because a failed invariant means "stop and investigate". The verdict
  carries the time it ran ("All 4 checks passed at 25 Dec, 02:40 pm") and "Run check again"; each invariant shows its
  promise in plain words, its badge, and the raw detail in monospace so an engineer can act on it. A request that failed
  is never shown as a failed ledger. Fraud stats follow as counts and ranked bars.
- **Review queue:** one card per hold, oldest first: the amount as the card heading, sender to receiver, note, age and
  time left before the automatic refund, the score on Hold Amber with its thresholds, and a table of every rule that
  fired with points and reason.
- **Users:** a table (name and email, joined, balance, wallet badge); admins show "Admin, no wallet" and no actions.
  "Manage" opens one account panel below the table (focus moves to its heading) with the status, Freeze… or Unfreeze…,
  and the status history ("Frozen by admin #37 (you)").
- **All transactions:** a table with nothing hidden (holds, blocked attempts, settlements); one party per line in
  "From → to", system accounts named "Funding (system)" and "Hold (system)", amounts without a sign. Status filter and
  page live in the URL, like History.

### Confirmation (signature, admin)
Every admin action that moves money or locks a wallet opens an inline confirmation instead of a modal, so the details
stay in view. It states the consequence in one sentence ("Deliver ₹12,000.00 to ravi@example.com? This can't be
undone."), focus moves to the "Yes, …" button, and Cancel returns focus to the button that opened it. The screen
changes only after the server answers; results and errors are announced in a polite live region, and "no answer" says
the outcome is unknown and that trying again is safe.

## Do's and Don'ts

### Do:
- **Do** show every amount with `formatRupees` (₹1,00,000.00, lakh grouping) and tabular figures in lists.
- **Do** pair every status colour with its word.
- **Do** say where the money is after every action, including the reference.
- **Do** keep text at 4.5:1 or more and component borders at 3:1 or more; measure, don't guess.
- **Do** give every chart a non-colour reading path (legend, labels, table).
- **Do** make every irreversible admin action say its consequence and wait for "Yes" before sending anything.
- **Do** show admins the time a health check ran, next to its verdict.

### Don't:
- **Don't** use Indigo Action for decoration, illustrations or large fills.
- **Don't** add a lighter text grey than Muted Ink (#4b5563).
- **Don't** show fraud scores, rule names or why a transfer was blocked to users (D18).
- **Don't** put a minus sign on a blocked or refunded transfer: that money never left, or came back.
- **Don't** draw a chart with two y-axes, a donut, or a number on every point.
- **Don't** update an admin screen optimistically for an action that moves money or freezes a wallet.
- **Don't** render user-written text (notes, names) as HTML anywhere; React's escaping is the defence, so never bypass it.
