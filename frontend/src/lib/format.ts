import type { Category, TransactionStatus, TransactionView } from '../api/types'

// All dates and times are shown in India time, the zone the backend uses for days (dashboard, limits, ODD_HOURS),
// so "today" on the screen and "today" in the daily limit are always the same day.
const zone = 'Asia/Kolkata'
const dateTime = new Intl.DateTimeFormat('en-IN', { day: 'numeric', month: 'short', hour: '2-digit', minute: '2-digit', timeZone: zone })
const dayMonth = new Intl.DateTimeFormat('en-IN', { day: 'numeric', month: 'short', timeZone: 'UTC' })

/** "2026-12-25T07:35:00Z" → "25 Dec, 01:05 pm" (India time). */
export function formatDateTime(iso: string): string {
  return dateTime.format(new Date(iso))
}

/**
 * "2026-12-25" (a calendar day, no time) → "25 Dec". Parsed and printed as UTC on purpose: a bare date has no zone,
 * and converting it to local time could shift it to the previous day west of Greenwich.
 */
export function formatDay(isoDate: string): string {
  return dayMonth.format(new Date(`${isoDate}T00:00:00Z`))
}

export const categoryLabel: Record<Category, string> = {
  FOOD: 'Food',
  TRAVEL: 'Travel',
  BILLS: 'Bills',
  SHOPPING: 'Shopping',
  RENT: 'Rent',
  OTHER: 'Other',
}

/** The fixed status vocabulary (DESIGN direction): one word per state, always shown with its colour. */
export const statusLabel: Record<TransactionStatus, string> = {
  COMPLETED: 'Completed',
  PENDING_REVIEW: 'On hold',
  BLOCKED: 'Blocked',
  REJECTED: 'Refunded', // a held transfer that was rejected or expired: the money went back to the sender
}

/** One plain line saying what a transaction was, from the user's point of view. */
export function describeTransaction(tx: TransactionView): string {
  if (tx.type === 'TOPUP') return 'Added money'
  if (tx.type === 'HOLD_REFUND') return 'Refund of a held transfer'
  const who = tx.counterpartyEmail ?? 'another user'
  return tx.direction === 'OUT' ? `To ${who}` : `From ${who}`
}
