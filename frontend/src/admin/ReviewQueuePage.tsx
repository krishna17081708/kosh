import { keepPreviousData, useMutation, useQuery, useQueryClient } from '@tanstack/react-query'
import { useEffect, useRef, useState } from 'react'
import { ApiError } from '../api/errors'
import { queryKeys } from '../api/queryClient'
import { formatDateTime } from '../lib/format'
import { formatRupees } from '../lib/money'
import { Alert } from '../ui/Alert'
import { Button } from '../ui/Button'
import { getReviewQueue, resolveHold } from './adminApi'
import { ruleLabel } from './labels'
import type { QueueItem } from './types'

type Decision = 'approve' | 'reject'

/** "2 h 5 min" from a number of milliseconds; whole minutes are enough for a 48-hour window. */
function duration(ms: number): string {
  const minutes = Math.max(0, Math.round(ms / 60_000))
  const h = Math.floor(minutes / 60)
  return h > 0 ? `${h} h ${minutes % 60} min` : `${minutes} min`
}

/**
 * Held transfers, oldest first (closest to the 48-hour auto-refund). The admin sees WHY each was held (score and every
 * rule that fired, D18 admin-only detail) and resolves it. The list changes only after the server answers: no
 * optimistic removal for a decision that moves money.
 */
export function ReviewQueuePage() {
  const queryClient = useQueryClient()
  const [page, setPage] = useState(0)
  const [announcement, setAnnouncement] = useState('')
  const queue = useQuery({
    queryKey: queryKeys.reviewQueue(page),
    queryFn: ({ signal }) => getReviewQueue(page, signal),
    placeholderData: keepPreviousData,
  })

  async function afterDecision(message: string) {
    setAnnouncement(message)
    // The queue, the stats and the ledger health all changed: refetch every admin query.
    await queryClient.invalidateQueries({ queryKey: queryKeys.allAdmin })
  }

  const data = queue.data
  return (
    <div className="space-y-4">
      {/* React 19 hoists <title> into <head>: each page names itself for tabs and screen readers. */}
      <title>Review queue · Kosh admin</title>
      <h1 className="text-2xl font-semibold text-ink">Review queue</h1>
      <p className="text-muted">Transfers held by the fraud engine. Approving delivers the money; rejecting returns it to the sender. Either can't be undone.</p>

      {/* One polite live region for the page: screen readers hear each decision's result. */}
      <div aria-live="polite">{announcement && <Alert tone="info">{announcement}</Alert>}</div>

      {queue.isPending ? (
        <p role="status" className="py-10 text-center text-muted">Loading…</p>
      ) : queue.isError || !data ? (
        <div className="space-y-3">
          <Alert>The queue couldn't be loaded.</Alert>
          <Button variant="secondary" onClick={() => queue.refetch()}>Try again</Button>
        </div>
      ) : data.items.length === 0 ? (
        <p className="rounded-card bg-surface p-10 text-center text-muted shadow-card">
          {page > 0 ? 'Nothing on this page.' : 'Nothing is waiting for review.'}
        </p>
      ) : (
        <ul className="space-y-4">
          {data.items.map((item) => (
            <li key={item.reference}>
              <HoldCard item={item} asOf={queue.dataUpdatedAt} onResolved={afterDecision} />
            </li>
          ))}
        </ul>
      )}

      {data && data.totalPages > 1 && (
        <nav aria-label="Pages" className="flex items-center justify-between gap-4">
          <Button variant="secondary" disabled={page === 0} onClick={() => setPage(page - 1)}>Previous</Button>
          <p className="text-sm text-muted">Page {page + 1} of {data.totalPages} · {data.totalItems} waiting</p>
          <Button variant="secondary" disabled={page + 1 >= data.totalPages} onClick={() => setPage(page + 1)}>Next</Button>
        </nav>
      )}
    </div>
  )
}

/**
 * `asOf` is when the queue was fetched (TanStack's dataUpdatedAt), not Date.now() during render: rendering stays
 * pure, and the ages are honest about the moment the data describes.
 */
function HoldCard({ item, asOf, onResolved }: { item: QueueItem; asOf: number; onResolved: (message: string) => Promise<void> }) {
  const [confirming, setConfirming] = useState<Decision | null>(null)
  const [problem, setProblem] = useState<string | null>(null)
  const confirmButton = useRef<HTMLButtonElement>(null)
  const triggers = { approve: useRef<HTMLButtonElement>(null), reject: useRef<HTMLButtonElement>(null) }

  const mutation = useMutation({
    mutationFn: (decision: Decision) => resolveHold(item.reference, decision),
    onSuccess: (r, decision) =>
      onResolved(
        decision === 'approve'
          ? `Approved: ${formatRupees(item.amount)} delivered to ${item.to}. Settlement ${r.settlementReference}.`
          : `Rejected: ${formatRupees(item.amount)} returned to ${item.from}. Settlement ${r.settlementReference}.`,
      ),
    onError: async (error) => {
      setConfirming(null)
      if (error instanceof ApiError && error.code === 'ALREADY_RESOLVED') {
        // Another admin, the expiry job, or our own earlier attempt that we never heard back from.
        await onResolved(`${item.reference} was already resolved, so nothing changed. The queue has been refreshed.`)
      } else if (error instanceof ApiError && error.code === 'RECEIVER_NOT_ACTIVE') {
        setProblem("The receiver's wallet is frozen, so this transfer can't be delivered. It can only be rejected.")
      } else if (error instanceof ApiError && error.status !== 0 && error.status < 500) {
        setProblem(error.message)
      } else {
        // Outcome unknown. Retrying is safe: if the first attempt went through, the server answers ALREADY_RESOLVED.
        setProblem("We didn't get an answer, so we can't tell whether the decision was saved. Trying again is safe.")
      }
    },
  })

  // Moving focus: to "Confirm" when asked, back to the button that opened it when cancelled. Both happen in an
  // effect, AFTER React has rendered: at the moment cancel() runs, the opening button isn't on the page yet.
  const returnFocusTo = useRef<Decision | null>(null)
  useEffect(() => {
    if (confirming) confirmButton.current?.focus()
    else if (returnFocusTo.current) {
      triggers[returnFocusTo.current].current?.focus()
      returnFocusTo.current = null
    }
  }, [confirming]) // eslint-disable-line react-hooks/exhaustive-deps -- `triggers` holds stable refs
  function cancel() {
    returnFocusTo.current = confirming
    setConfirming(null)
  }

  const now = asOf
  const busy = mutation.isPending
  return (
    <article aria-labelledby={`hold-${item.reference}`} className="rounded-card bg-surface p-6 shadow-card">
      <div className="flex flex-wrap items-start justify-between gap-4">
        <div className="min-w-0">
          <h2 id={`hold-${item.reference}`} className="text-xl font-semibold text-ink">{formatRupees(item.amount)}</h2>
          <p className="mt-1 break-words text-ink">
            {item.from} <span className="text-muted">to</span> {item.to}
          </p>
          <p className="mt-1 text-sm text-muted">
            {item.note ? `“${item.note}” · ` : ''}Held {formatDateTime(item.createdAt)} ({duration(now - Date.parse(item.createdAt))} ago) ·
            refunded automatically in {duration(Date.parse(item.expiresAt) - now)}
          </p>
          <p className="mt-1 text-xs text-muted">Reference {item.reference}</p>
        </div>
        <p className="rounded-control bg-hold-tint px-3 py-2 text-sm text-hold">
          Score <span className="text-lg font-semibold">{item.score}</span> <span className="text-xs">(review 40–69, block 70+)</span>
        </p>
      </div>

      <table className="mt-4 w-full text-sm">
        <caption className="sr-only">Rules that fired</caption>
        <thead className="text-left text-muted">
          <tr>
            <th className="py-1 font-medium">Rule</th>
            <th className="py-1 text-right font-medium">Points</th>
            <th className="py-1 pl-4 font-medium">Why</th>
          </tr>
        </thead>
        <tbody>
          {item.triggeredRules.map((r) => (
            <tr key={r.rule} className="border-t border-line align-top">
              <td className="py-1.5">{ruleLabel[r.rule] ?? r.rule}</td>
              <td className="py-1.5 text-right tabular-nums">{r.points}</td>
              <td className="py-1.5 pl-4 text-muted">{r.detail}</td>
            </tr>
          ))}
        </tbody>
      </table>

      <div className="mt-4 space-y-3">
        {problem && <Alert>{problem}</Alert>}
        {confirming ? (
          <div role="group" aria-label="Confirm decision" className="rounded-control bg-canvas p-4">
            <p className="text-sm text-ink">
              {confirming === 'approve'
                ? `Deliver ${formatRupees(item.amount)} to ${item.to}? This can't be undone.`
                : `Return ${formatRupees(item.amount)} to ${item.from}? This can't be undone.`}
            </p>
            <div className="mt-3 flex flex-wrap gap-3">
              <Button ref={confirmButton} loading={busy} loadingText={confirming === 'approve' ? 'Approving…' : 'Rejecting…'}
                onClick={() => { setProblem(null); mutation.mutate(confirming) }}>
                {confirming === 'approve' ? 'Yes, approve' : 'Yes, reject'}
              </Button>
              <Button variant="secondary" disabled={busy} onClick={cancel}>Cancel</Button>
            </div>
          </div>
        ) : (
          <div className="flex flex-wrap gap-3">
            <Button ref={triggers.approve} onClick={() => setConfirming('approve')}>Approve…</Button>
            <Button ref={triggers.reject} variant="secondary" onClick={() => setConfirming('reject')}>Reject…</Button>
          </div>
        )}
      </div>
    </article>
  )
}
