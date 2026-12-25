import type { TransactionView } from '../api/types'
import { categoryLabel, describeTransaction, formatDateTime } from '../lib/format'
import { formatRupees } from '../lib/money'
import { StatusBadge } from '../ui/StatusBadge'

/**
 * A sign only when money actually moved for this user: a blocked transfer never left the wallet, and a refunded
 * one came back, so neither gets a minus that would suggest the balance went down.
 */
function signFor(tx: TransactionView): string {
  if (tx.status === 'BLOCKED' || tx.status === 'REJECTED') return ''
  return tx.direction === 'OUT' ? '−' : '+'
}

/**
 * Transactions as a list of rows: what it was, when, its status, and the signed amount. Shared by the dashboard
 * (5 recent) and History (step 7). Money out is shown with a minus sign, not only a colour.
 */
export function TransactionList({ items }: { items: TransactionView[] }) {
  return (
    <ul className="divide-y divide-line">
      {items.map((tx) => (
        <li key={tx.reference} className="flex items-center gap-4 py-3">
          <div className="min-w-0 flex-1">
            <p className="truncate font-medium text-ink">{describeTransaction(tx)}</p>
            <p className="truncate text-sm text-muted">
              {formatDateTime(tx.createdAt)}
              {tx.note ? ` · ${tx.note}` : ''}
              {tx.category && tx.type === 'TRANSFER' ? ` · ${categoryLabel[tx.category]}` : ''}
            </p>
          </div>
          <StatusBadge status={tx.status} />
          <p className="w-32 text-right font-medium tabular-nums text-ink">
            {signFor(tx)}
            {formatRupees(tx.amount)}
          </p>
        </li>
      ))}
    </ul>
  )
}
