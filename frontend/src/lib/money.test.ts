import { describe, expect, it } from 'vitest'
import { formatRupees, parseAmountInput, sumForDisplay } from './money'

describe('parseAmountInput', () => {
  it('accepts whole rupees and up to 2 decimals, returning the exact string', () => {
    expect(parseAmountInput('250')).toEqual({ ok: true, value: '250' })
    expect(parseAmountInput(' 1,000.50 ')).toEqual({ ok: true, value: '1000.50' })
    expect(parseAmountInput('1.00')).toEqual({ ok: true, value: '1.00' })
  })

  it('rejects, never rounds, more than 2 decimals (D16)', () => {
    expect(parseAmountInput('10.005').ok).toBe(false)
  })

  it('rejects below ₹1, negatives, words and empty input', () => {
    for (const bad of ['0.99', '-5', 'ten', '', '1e3', '.50']) {
      expect(parseAmountInput(bad).ok, bad).toBe(false)
    }
  })
})

describe('formatRupees', () => {
  it('uses Indian grouping and 2 decimals', () => {
    expect(formatRupees(100000)).toBe('₹1,00,000.00')
    expect(formatRupees(10.1)).toBe('₹10.10') // the backend sent 10.10; JSON parsing made it 10.1
  })
})

describe('sumForDisplay', () => {
  it('adds in whole paise, so 0.1 + 0.2 is exactly 0.30', () => {
    expect(0.1 + 0.2).not.toBe(0.3) // the problem
    expect(sumForDisplay([0.1, 0.2])).toBe(0.3)
    expect(sumForDisplay([1.1, 2.2, 3.3])).toBe(6.6)
    expect(sumForDisplay([])).toBe(0)
  })
})
