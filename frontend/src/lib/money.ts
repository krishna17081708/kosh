/**
 * Money on the frontend: the backend owns all arithmetic (BigDecimal). The frontend only
 *  - validates what the user typed and sends it as a STRING (Spring accepts "10.10" for a BigDecimal), and
 *  - formats numbers the backend returned, for display.
 * It never adds or subtracts amounts: 0.1 + 0.2 === 0.30000000000000004 in JavaScript.
 */

const rupees = new Intl.NumberFormat('en-IN', { style: 'currency', currency: 'INR' })

/** 37700 → "₹37,700.00"; 100000 → "₹1,00,000.00" (Indian lakh grouping from the en-IN locale). */
export function formatRupees(amount: number): string {
  return rupees.format(amount)
}

const compact = new Intl.NumberFormat('en-IN', {
  style: 'currency',
  currency: 'INR',
  notation: 'compact',
  maximumFractionDigits: 1,
})

/** For chart axes only: 12000 → "₹12K", 150000 → "₹1.5L". Never for an amount the user must read exactly. */
export function formatRupeesCompact(amount: number): string {
  return compact.format(amount)
}

/**
 * A total for DISPLAY, added in whole paise (integers), so no floating-point error appears in the result.
 * Math.round fixes the tiny error in amount * 100 itself (e.g. 1.1 * 100 = 110.00000000000001).
 * The backend remains the source of truth for every balance; this only sums numbers already on the screen.
 */
export function sumForDisplay(amounts: number[]): number {
  return amounts.reduce((paise, a) => paise + Math.round(a * 100), 0) / 100
}

export type AmountInput = { ok: true; value: string } | { ok: false; error: string }

/**
 * Same rules as the backend (D16): at least ₹1, at most 2 decimals, rejected never rounded. Commas are allowed for
 * typing comfort ("1,000.50") and removed. The server checks again; this is only for a fast, friendly message.
 */
export function parseAmountInput(raw: string): AmountInput {
  const cleaned = raw.trim().replaceAll(',', '')
  if (cleaned === '') return { ok: false, error: 'Enter an amount.' }
  if (!/^\d+(\.\d{1,2})?$/.test(cleaned)) {
    return { ok: false, error: 'Enter an amount in rupees with at most 2 decimal places, for example 250 or 250.50.' }
  }
  // Compare in whole paise as integers: no floating point involved. Number(...) is safe below 2^53 paise.
  const [whole, fraction = ''] = cleaned.split('.')
  const paise = Number(whole) * 100 + Number(fraction.padEnd(2, '0'))
  if (paise < 100) return { ok: false, error: 'The minimum amount is ₹1.00.' }
  if (!Number.isSafeInteger(paise)) return { ok: false, error: 'That amount is too large.' }
  return { ok: true, value: cleaned }
}
