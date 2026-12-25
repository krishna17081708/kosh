import { keepPreviousData, useMutation, useQuery, useQueryClient } from '@tanstack/react-query'
import { useEffect, useRef, useState } from 'react'
import { ApiError } from '../api/errors'
import { queryKeys } from '../api/queryClient'
import { useAuth } from '../auth/AuthContext'
import { formatDateTime } from '../lib/format'
import { formatRupees } from '../lib/money'
import { Alert } from '../ui/Alert'
import { Button } from '../ui/Button'
import { getStatusChanges, getUsers, setFrozen } from './adminApi'
import type { AdminUser } from './types'

const walletTone = { ACTIVE: 'bg-success-tint text-success', FROZEN: 'bg-danger-tint text-danger' } as const
const walletWord = { ACTIVE: 'Active', FROZEN: 'Frozen' } as const

function WalletBadge({ status }: { status: 'ACTIVE' | 'FROZEN' }) {
  return (
    <span className={`inline-block rounded-full px-2.5 py-0.5 text-xs font-medium ${walletTone[status]}`}>
      {walletWord[status]}
    </span>
  )
}

/**
 * Every user, newest first, with their wallet. Choosing "Manage" opens one account below the table: its status,
 * freeze / unfreeze behind a confirmation, and its audit trail. One open panel at a time keeps the table scannable
 * and gives the destructive action room to explain itself.
 */
export function UsersPage() {
  const [page, setPage] = useState(0)
  const [selectedId, setSelectedId] = useState<number | null>(null)
  const users = useQuery({
    queryKey: queryKeys.adminUsers(page),
    queryFn: ({ signal }) => getUsers(page, signal),
    placeholderData: keepPreviousData,
  })
  const data = users.data
  // Look the selected user up in the fresh data, so the panel always shows the server's latest status.
  const selected = data?.items.find((u) => u.id === selectedId) ?? null

  return (
    <div className="space-y-4">
      {/* React 19 hoists <title> into <head>: each page names itself for tabs and screen readers. */}
      <title>Users · Kosh admin</title>
      <h1 className="text-2xl font-semibold text-ink">Users</h1>
      <p className="text-muted">A frozen wallet can't send, receive or add money. Every change is recorded with the admin who made it.</p>

      {users.isPending ? (
        <p role="status" className="py-10 text-center text-muted">Loading…</p>
      ) : users.isError || !data ? (
        <div className="space-y-3">
          <Alert>The user list couldn't be loaded.</Alert>
          <Button variant="secondary" onClick={() => users.refetch()}>Try again</Button>
        </div>
      ) : (
        <div className="overflow-x-auto rounded-card bg-surface shadow-card">
          <table className="w-full text-sm">
            <caption className="sr-only">Users, newest first</caption>
            <thead className="text-left text-muted">
              <tr>
                <th className="px-4 py-3 font-medium">Name</th>
                <th className="px-4 py-3 font-medium">Joined</th>
                <th className="px-4 py-3 text-right font-medium">Balance</th>
                <th className="px-4 py-3 font-medium">Wallet</th>
                <th className="px-4 py-3"><span className="sr-only">Actions</span></th>
              </tr>
            </thead>
            <tbody>
              {data.items.map((u) => (
                <tr key={u.id} className={`border-t border-line ${u.id === selectedId ? 'bg-canvas' : ''}`}>
                  <td className="px-4 py-3">
                    <span className="block text-ink">{u.fullName}</span>
                    <span className="block break-all text-muted">{u.email}</span>
                  </td>
                  <td className="px-4 py-3 whitespace-nowrap text-muted">{formatDateTime(u.createdAt)}</td>
                  <td className="px-4 py-3 text-right tabular-nums">{u.balance === null ? '–' : formatRupees(u.balance)}</td>
                  <td className="px-4 py-3">
                    {u.walletStatus ? <WalletBadge status={u.walletStatus} /> : <span className="text-muted">Admin, no wallet</span>}
                  </td>
                  <td className="px-4 py-3 text-right">
                    {u.walletId !== null && (
                      <Button variant="secondary" aria-expanded={u.id === selectedId} aria-controls="account-panel"
                        aria-label={`Manage ${u.email}`}
                        onClick={() => setSelectedId(u.id === selectedId ? null : u.id)}>
                        Manage
                      </Button>
                    )}
                  </td>
                </tr>
              ))}
            </tbody>
          </table>
        </div>
      )}

      {data && data.totalPages > 1 && (
        <nav aria-label="Pages" className="flex items-center justify-between gap-4">
          <Button variant="secondary" disabled={page === 0} onClick={() => setPage(page - 1)}>Previous</Button>
          <p className="text-sm text-muted">Page {page + 1} of {data.totalPages} · {data.totalItems} users</p>
          <Button variant="secondary" disabled={page + 1 >= data.totalPages} onClick={() => setPage(page + 1)}>Next</Button>
        </nav>
      )}

      {/* key: a different user gets a fresh panel, so no confirmation or error leaks from one account to another. */}
      {selected && selected.walletId !== null && <AccountPanel key={selected.id} user={selected} walletId={selected.walletId} />}
    </div>
  )
}

function AccountPanel({ user, walletId }: { user: AdminUser; walletId: number }) {
  const queryClient = useQueryClient()
  const { auth } = useAuth()
  const myId = auth.status === 'signed-in' ? auth.me.id : null
  const frozen = user.walletStatus === 'FROZEN'
  const [confirming, setConfirming] = useState(false)
  const [problem, setProblem] = useState<string | null>(null)
  const [announcement, setAnnouncement] = useState('')
  const heading = useRef<HTMLHeadingElement>(null)
  const trigger = useRef<HTMLButtonElement>(null)
  const confirmButton = useRef<HTMLButtonElement>(null)

  const history = useQuery({
    queryKey: queryKeys.statusChanges(walletId),
    queryFn: ({ signal }) => getStatusChanges(walletId, signal),
  })

  const mutation = useMutation({
    mutationFn: (freeze: boolean) => setFrozen(walletId, freeze),
    onSuccess: async (r) => {
      setConfirming(false)
      setAnnouncement(r.status === 'FROZEN' ? `${user.email}'s wallet is frozen.` : `${user.email}'s wallet is active again.`)
      // The list, this trail and the overview all changed: refetch every admin query.
      await queryClient.invalidateQueries({ queryKey: queryKeys.allAdmin })
    },
    onError: (error) => {
      setConfirming(false)
      if (error instanceof ApiError && error.status !== 0 && error.status < 500) setProblem(error.message)
      // Unknown outcome. Retrying is safe: freezing a frozen wallet is a no-op on the server.
      else setProblem("We didn't get an answer, so we can't tell whether the change was saved. Trying again is safe.")
    },
  })

  // Opening the panel moves focus to its heading, so keyboard and screen-reader users land where the content is.
  useEffect(() => heading.current?.focus(), [])
  // Same pattern as the review queue: move focus after React has rendered the button we want.
  const wasConfirming = useRef(false)
  useEffect(() => {
    if (confirming) confirmButton.current?.focus()
    else if (wasConfirming.current) trigger.current?.focus()
    wasConfirming.current = confirming
  }, [confirming])

  const busy = mutation.isPending
  return (
    <section id="account-panel" aria-labelledby="account-heading" className="space-y-4 rounded-card bg-surface p-6 shadow-card">
      <div className="flex flex-wrap items-start justify-between gap-4">
        <div className="min-w-0">
          <h2 id="account-heading" ref={heading} tabIndex={-1} className="text-xl font-semibold text-ink">{user.fullName}</h2>
          <p className="break-all text-muted">{user.email} · wallet {walletId}</p>
        </div>
        {user.walletStatus && <WalletBadge status={user.walletStatus} />}
      </div>

      <div aria-live="polite">{announcement && <Alert tone="info">{announcement}</Alert>}</div>
      {problem && <Alert>{problem}</Alert>}

      {confirming ? (
        <div role="group" aria-label="Confirm change" className="rounded-control bg-canvas p-4">
          <p className="text-sm text-ink">
            {frozen
              ? `Unfreeze ${user.email}? They will be able to send, receive and add money again.`
              : `Freeze ${user.email}? They won't be able to send, receive or add money. Held transfers to them can only be rejected.`}
          </p>
          <div className="mt-3 flex flex-wrap gap-3">
            <Button ref={confirmButton} loading={busy} loadingText={frozen ? 'Unfreezing…' : 'Freezing…'}
              onClick={() => { setProblem(null); mutation.mutate(!frozen) }}>
              {frozen ? 'Yes, unfreeze' : 'Yes, freeze'}
            </Button>
            <Button variant="secondary" disabled={busy} onClick={() => setConfirming(false)}>Cancel</Button>
          </div>
        </div>
      ) : (
        <Button ref={trigger} variant={frozen ? 'primary' : 'secondary'} onClick={() => setConfirming(true)}>
          {frozen ? 'Unfreeze…' : 'Freeze…'}
        </Button>
      )}

      <div>
        <h3 className="font-semibold text-ink">Status history</h3>
        {history.isPending ? (
          <p role="status" className="py-3 text-muted">Loading…</p>
        ) : history.isError ? (
          <p className="py-3 text-muted">The history couldn't be loaded.</p>
        ) : history.data.length === 0 ? (
          <p className="py-3 text-muted">Never frozen.</p>
        ) : (
          <ol className="mt-2 space-y-1 text-sm">
            {history.data.map((c) => (
              <li key={`${c.changedAt}-${c.newStatus}`} className="text-ink">
                <span className="text-muted">{formatDateTime(c.changedAt)}</span>{' · '}
                {c.newStatus === 'FROZEN' ? 'Frozen' : 'Unfrozen'} by admin #{c.changedBy}
                {c.changedBy === myId ? ' (you)' : ''}
              </li>
            ))}
          </ol>
        )}
      </div>
    </section>
  )
}
