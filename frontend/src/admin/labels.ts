import type { InvariantResult } from './types'

/** Fraud rule codes → words an admin reads at a glance (the code stays visible in the detail for searching logs). */
export const ruleLabel: Record<string, string> = {
  LARGE_AMOUNT: 'Large amount',
  HIGH_VELOCITY: 'Many attempts',
  NEW_RECIPIENT_LARGE: 'Large, new recipient',
  NEW_ACCOUNT: 'New account',
  ODD_HOURS: 'Odd hours',
  FAN_OUT: 'Many recipients',
  BALANCE_DRAIN: 'Drains balance',
}

/** Each invariant (PLAN §4, D21) as a name and the promise it checks. */
export const invariantText: Record<InvariantResult['name'], { title: string; promise: string }> = {
  ENTRIES_SUM_TO_ZERO: { title: 'Entries balance', promise: "Every transaction's ledger entries add up to zero." },
  BALANCE_EQUALS_ENTRIES: { title: 'Balances match entries', promise: "Every account's balance equals the sum of its entries." },
  HOLD_EQUALS_PENDING: { title: 'Held money matches holds', promise: 'The hold account equals the sum of transfers on hold.' },
  NO_OVERDUE_HOLDS: { title: 'No overdue holds', promise: 'No hold is waiting past 48 hours plus one job run.' },
}
