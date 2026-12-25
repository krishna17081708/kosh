import type { DashboardSummary } from '../api/types'
import { categoryLabel } from '../lib/format'
import { formatRupees } from '../lib/money'

/**
 * Spending by category as ranked horizontal bars in one hue: the reader compares parts, and bars on one baseline
 * compare more exactly than a pie or donut. Every value is printed, so no tooltip or table is needed.
 */
export function CategoryBars({ items }: { items: DashboardSummary['spendingByCategory'] }) {
  const ranked = items.filter((c) => c.amount > 0).sort((a, b) => b.amount - a.amount)
  if (ranked.length === 0) return <p className="py-10 text-center text-muted">No spending in this period.</p>
  const max = ranked[0].amount

  return (
    <ul className="space-y-3">
      {ranked.map((c) => (
        <li key={c.category} className="grid grid-cols-[5.5rem_1fr_auto] items-center gap-3 text-sm">
          <span className="text-muted">{categoryLabel[c.category]}</span>
          <span className="h-3" aria-hidden="true">
            <span className="block h-full rounded-r bg-series-in" style={{ width: `${(c.amount / max) * 100}%` }} />
          </span>
          <span className="font-medium tabular-nums text-ink">{formatRupees(c.amount)}</span>
        </li>
      ))}
    </ul>
  )
}
