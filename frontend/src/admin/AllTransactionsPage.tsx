import { keepPreviousData, useQuery } from '@tanstack/react-query'
import { useSearchParams } from 'react-router'
import { queryKeys } from '../api/queryClient'
import { formatDateTime } from '../lib/format'
import { formatRupees } from '../lib/money'
import { Alert } from '../ui/Alert'
import { Button } from '../ui/Button'
import { StatusBadge } from '../ui/StatusBadge'
import { getAllTransactions } from './adminApi'
import type { AdminTransaction } from './types'

type Status = AdminTransaction['status']
const filters: { value: Status | null; label: string }[] = [
  { value: null, label: 'All' },
  { value: 'COMPLETED', label: 'Completed' },
  { value: 'PENDING_REVIEW', label: 'On hold' },
  { value: 'BLOCKED', label: 'Blocked' },
  { value: 'REJECTED', label: 'Refunded' },
]
const typeLabel: Record<AdminTransaction['type'], string> = {
  TOPUP: 'Added money',
  TRANSFER: 'Transfer',
  HOLD_RELEASE: 'Hold released',
  HOLD_REFUND: 'Hold refunded',
}
/** System accounts come back as their type name; say what they are. A missing side (a top-up's source) is a dash. */
function party(name: string | null): string {
  if (name === 'SYSTEM_FUNDING') return 'Funding (system)'
  if (name === 'SYSTEM_HOLD') return 'Hold (system)'
  return name ?? '–'
}

/**
 * Every transaction in Kosh, newest first. Unlike a user's History, nothing is hidden: incoming holds, blocked attempts
 * and the HOLD_RELEASE / HOLD_REFUND settlements all appear, because the admin's job is to see the whole ledger.
 * Same URL-state pattern as History (?status=BLOCKED&page=2), but a table: admins compare rows, users read a list.
 */
export function AllTransactionsPage() {
  const [params, setParams] = useSearchParams()
  const status = filters.find((f) => f.value === params.get('status'))?.value ?? null
  const page = Math.max(1, Number.parseInt(params.get('page') ?? '1', 10) || 1)

  const query = useQuery({
    queryKey: queryKeys.adminTransactions(status, page),
    queryFn: ({ signal }) => getAllTransactions({ status: status ?? undefined, page: page - 1 }, signal),
    placeholderData: keepPreviousData,
  })

  function go(next: { status?: Status | null; page?: number }) {
    const s = next.status === undefined ? status : next.status
    const p = next.page ?? 1 // a new filter starts again at page 1
    const search = new URLSearchParams()
    if (s) search.set('status', s)
    if (p > 1) search.set('page', String(p))
    setParams(search)
  }

  const data = query.data
  return (
    <section className="space-y-4">
      {/* React 19 hoists <title> into <head>: each page names itself for tabs and screen readers. */}
      <title>All transactions · Kosh admin</title>
      <h1 className="text-2xl font-semibold text-ink">All transactions</h1>

      <div role="group" aria-label="Show" className="flex flex-wrap gap-2">
        {filters.map((f) => (
          <button
            key={f.label}
            type="button"
            aria-pressed={status === f.value}
            onClick={() => go({ status: f.value })}
            className="rounded-full border border-control px-3 py-1.5 text-sm font-medium text-muted hover:text-ink
              aria-pressed:border-accent aria-pressed:bg-accent-tint aria-pressed:text-accent"
          >
            {f.label}
          </button>
        ))}
      </div>

      {query.isPending ? (
        <p role="status" className="py-10 text-center text-muted">Loading…</p>
      ) : query.isError || !data ? (
        <div className="space-y-3">
          <Alert>Transactions couldn't be loaded.</Alert>
          <Button variant="secondary" onClick={() => query.refetch()}>Try again</Button>
        </div>
      ) : data.items.length === 0 ? (
        <p className="rounded-card bg-surface p-10 text-center text-muted shadow-card">
          {page > 1 ? 'There is nothing on this page.' : 'No transactions match this filter.'}
        </p>
      ) : (
        <div className="overflow-x-auto rounded-card bg-surface shadow-card" aria-busy={query.isFetching || undefined}>
          <table className="w-full text-sm">
            <caption className="sr-only">Transactions, newest first</caption>
            <thead className="text-left text-muted">
              <tr>
                <th className="px-4 py-3 font-medium">When</th>
                <th className="px-4 py-3 font-medium">What</th>
                <th className="px-4 py-3 font-medium">From → to</th>
                <th className="px-4 py-3 text-right font-medium">Amount</th>
                <th className="px-4 py-3 font-medium">Status</th>
              </tr>
            </thead>
            <tbody>
              {data.items.map((t) => (
                <tr key={t.reference} className="border-t border-line align-top">
                  <td className="px-4 py-3 whitespace-nowrap text-muted">{formatDateTime(t.createdAt)}</td>
                  <td className="px-4 py-3">
                    <span className="block text-ink">{typeLabel[t.type]}</span>
                    {t.note && <span className="block text-muted">“{t.note}”</span>}
                    <span className="block text-xs text-muted">{t.reference}</span>
                  </td>
                  {/* One party per line: long emails wrap at their own boundary instead of breaking mid-name. */}
                  <td className="px-4 py-3 [overflow-wrap:anywhere]">
                    <span className="block">{party(t.from)}</span>
                    <span className="block"><span className="text-muted" aria-label="to">→ </span>{party(t.to)}</span>
                  </td>
                  {/* No sign: an admin sees movements between two accounts, not money in or out of "their" wallet. */}
                  <td className="px-4 py-3 text-right tabular-nums whitespace-nowrap">{formatRupees(t.amount)}</td>
                  <td className="px-4 py-3"><StatusBadge status={t.status} /></td>
                </tr>
              ))}
            </tbody>
          </table>
        </div>
      )}

      {data && data.totalPages > 1 && (
        <nav aria-label="Pages" className="flex items-center justify-between gap-4">
          <Button variant="secondary" disabled={page <= 1} onClick={() => go({ page: page - 1 })}>Previous</Button>
          <p className="text-sm text-muted" aria-live="polite">
            Page {Math.min(page, data.totalPages)} of {data.totalPages} · {data.totalItems} transactions
          </p>
          <Button variant="secondary" disabled={page >= data.totalPages} onClick={() => go({ page: page + 1 })}>Next</Button>
        </nav>
      )}
    </section>
  )
}
