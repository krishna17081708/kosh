import { keepPreviousData, useQuery } from '@tanstack/react-query'
import { Link, useSearchParams } from 'react-router'
import { getTransactions } from '../api/endpoints'
import { queryKeys } from '../api/queryClient'
import type { TransactionType } from '../api/types'
import { TransactionList } from '../transactions/TransactionList'
import { Alert } from '../ui/Alert'
import { Button } from '../ui/Button'

const PAGE_SIZE = 20
const filters: { value: TransactionType | null; label: string }[] = [
  { value: null, label: 'All' },
  { value: 'TRANSFER', label: 'Transfers' },
  { value: 'TOPUP', label: 'Added money' },
]

/**
 * Filter and page live in the URL (?type=TRANSFER&page=2), not in component state: a reload, the back button and a
 * copied link all show the same page. The URL page is 1-based for people; the API's is 0-based.
 */
export function HistoryPage() {
  const [params, setParams] = useSearchParams()
  const type = filters.find((f) => f.value === params.get('type'))?.value ?? null
  const page = Math.max(1, Number.parseInt(params.get('page') ?? '1', 10) || 1)

  const query = useQuery({
    queryKey: queryKeys.transactions({ type, page, size: PAGE_SIZE }),
    queryFn: ({ signal }) => getTransactions({ type: type ?? undefined, page: page - 1, size: PAGE_SIZE }, signal),
    // Keep showing the current page while the next one loads, instead of flashing an empty "Loading…" card.
    placeholderData: keepPreviousData,
  })

  function go(next: { type?: TransactionType | null; page?: number }) {
    const t = next.type === undefined ? type : next.type
    const p = next.page ?? 1 // a new filter starts again at page 1
    const search = new URLSearchParams()
    if (t) search.set('type', t)
    if (p > 1) search.set('page', String(p))
    setParams(search)
  }

  const data = query.data
  return (
    <section className="space-y-4">
      {/* React 19 hoists <title> into <head>: each page names itself for tabs and screen readers. */}
      <title>History · Kosh</title>
      <h1 className="text-2xl font-semibold text-ink">History</h1>

      {/* A filter is a choice between views, so it's a group of toggle buttons with aria-pressed, not links. */}
      <div role="group" aria-label="Show" className="flex flex-wrap gap-2">
        {filters.map((f) => (
          <button
            key={f.label}
            type="button"
            aria-pressed={type === f.value}
            onClick={() => go({ type: f.value })}
            className="rounded-full border border-control px-3 py-1.5 text-sm font-medium text-muted hover:text-ink
              aria-pressed:border-accent aria-pressed:bg-accent-tint aria-pressed:text-accent"
          >
            {f.label}
          </button>
        ))}
      </div>

      <div className="rounded-card bg-surface px-6 py-2 shadow-card" aria-busy={query.isFetching || undefined}>
        {query.isPending ? (
          <p role="status" className="grid h-40 place-items-center text-sm text-muted">Loading…</p>
        ) : query.isError || !data ? (
          <div className="space-y-3 py-4">
            <Alert>Your history couldn't be loaded. Check your connection and try again.</Alert>
            <Button variant="secondary" onClick={() => query.refetch()}>Try again</Button>
          </div>
        ) : data.items.length === 0 ? (
          <p className="py-10 text-center text-muted">
            {page > 1 ? 'There is nothing on this page.' : type ? 'No transactions of this kind yet.' : 'No transactions yet.'}{' '}
            {page > 1 ? (
              <button type="button" onClick={() => go({ page: 1 })} className="text-accent underline underline-offset-2">Go to the first page</button>
            ) : (
              <Link to="/add-money" className="text-accent underline underline-offset-2">Add money</Link>
            )}
          </p>
        ) : (
          <TransactionList items={data.items} />
        )}
      </div>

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
