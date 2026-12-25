import { useQuery } from '@tanstack/react-query'
import type { ReactNode } from 'react'
import { queryKeys } from '../api/queryClient'
import { formatDateTime } from '../lib/format'
import { Alert } from '../ui/Alert'
import { Button } from '../ui/Button'
import { getFraudStats, getLedgerHealth } from './adminApi'
import { invariantText, ruleLabel } from './labels'
import type { FraudDecision, LedgerHealthReport, ReviewOutcome } from './types'

const decisionWords: Record<FraudDecision, string> = { ALLOW: 'Allowed', REVIEW: 'Held for review', BLOCK: 'Blocked' }
const outcomeWords: Record<ReviewOutcome, string> = { APPROVED: 'Approved', REJECTED: 'Rejected', EXPIRED: 'Expired (refunded)' }

/**
 * Admin Overview: how the fraud engine has been deciding, and whether the ledger's 4 promises hold right now.
 * The health check is a full scan, so it runs once on arrival and again only when the admin asks; it is never
 * cached as "fresh" for long, and the time it ran is always shown next to the verdict.
 */
export function OverviewPage() {
  const stats = useQuery({ queryKey: queryKeys.fraudStats, queryFn: ({ signal }) => getFraudStats(signal) })
  const health = useQuery({
    queryKey: queryKeys.ledgerHealth,
    queryFn: ({ signal }) => getLedgerHealth(signal),
    staleTime: 0,
    refetchOnWindowFocus: false, // a full scan on every tab switch would be wasteful; "Run check again" is explicit
  })

  return (
    <div className="space-y-6">
      <h1 className="text-2xl font-semibold text-ink">Overview</h1>

      <section aria-labelledby="health-heading" className="rounded-card bg-surface p-6 shadow-card">
        <div className="flex flex-wrap items-baseline justify-between gap-4">
          <h2 id="health-heading" className="font-semibold text-ink">Ledger health</h2>
          <Button variant="secondary" loading={health.isFetching} loadingText="Checking…" onClick={() => health.refetch()}>
            Run check again
          </Button>
        </div>
        <div className="mt-4">
          {health.isPending ? (
            <p role="status" className="py-6 text-sm text-muted">Running the 4 checks…</p>
          ) : health.isError || !health.data ? (
            <Alert>The health check couldn't run. This says nothing about the ledger itself; try again.</Alert>
          ) : (
            <HealthReport report={health.data} />
          )}
        </div>
      </section>

      <section aria-labelledby="fraud-heading" className="rounded-card bg-surface p-6 shadow-card">
        <h2 id="fraud-heading" className="font-semibold text-ink">
          Fraud decisions <span className="ml-2 text-sm font-normal text-muted">All time</span>
        </h2>
        {stats.isPending ? (
          <p role="status" className="py-6 text-sm text-muted">Loading…</p>
        ) : stats.isError || !stats.data ? (
          <div className="mt-4 space-y-3">
            <Alert>Fraud statistics couldn't be loaded.</Alert>
            <Button variant="secondary" onClick={() => stats.refetch()}>Try again</Button>
          </div>
        ) : (
          <div className="mt-4 grid gap-8 lg:grid-cols-2">
            <div className="space-y-6">
              <CountList title="Engine decisions" entries={(['ALLOW', 'REVIEW', 'BLOCK'] as const).map((d) => [decisionWords[d], stats.data.decisions[d] ?? 0])} />
              <CountList title="Review outcomes" entries={(['APPROVED', 'REJECTED', 'EXPIRED'] as const).map((o) => [outcomeWords[o], stats.data.reviewOutcomes[o] ?? 0])} />
            </div>
            <TopRules rules={stats.data.topRules} />
          </div>
        )}
      </section>
    </div>
  )
}

/**
 * The verdict, WHEN it was true, and each check with its promise. A pass is a statement about the moment of the
 * check, not a guarantee about now, so the time is part of the verdict, not a footnote.
 */
function HealthReport({ report }: { report: LedgerHealthReport }) {
  return (
    <div className="space-y-4">
      <p className={`rounded-control px-3 py-2.5 text-sm ${report.healthy ? 'bg-success-tint text-success' : 'bg-danger-tint text-danger'}`} role="status">
        <span className="font-semibold">{report.healthy ? 'All 4 checks passed' : 'At least one check failed'}</span> at{' '}
        {formatDateTime(report.checkedAt)}.
        {!report.healthy && ' Stop and investigate before resolving holds: the details below list the first offending ids.'}
      </p>
      <ul className="divide-y divide-line">
        {report.invariants.map((inv) => (
          <li key={inv.name} className="flex gap-4 py-3">
            <span className={`h-fit rounded-full px-2.5 py-0.5 text-xs font-medium ${inv.ok ? 'bg-success-tint text-success' : 'bg-danger-tint text-danger'}`}>
              {inv.ok ? 'Passed' : 'Failed'}
            </span>
            <div className="min-w-0">
              <p className="font-medium text-ink">{invariantText[inv.name]?.title ?? inv.name}</p>
              <p className="text-sm text-muted">{invariantText[inv.name]?.promise}</p>
              <p className="mt-1 text-xs break-words text-muted">
                <code>{inv.name}</code>: {inv.detail}
              </p>
            </div>
          </li>
        ))}
      </ul>
    </div>
  )
}

function CountList({ title, entries }: { title: string; entries: [string, number][] }) {
  return (
    <div>
      <h3 className="text-sm font-medium text-muted">{title}</h3>
      <dl className="mt-2 grid grid-cols-3 gap-3">
        {entries.map(([label, count]) => (
          <div key={label} className="rounded-control bg-canvas px-3 py-2">
            <dt className="text-xs text-muted">{label}</dt>
            <dd className="text-xl font-semibold text-ink">{count.toLocaleString('en-IN')}</dd>
          </div>
        ))}
      </dl>
    </div>
  )
}

/** Which rules fire most: ranked bars in one hue, the count printed at each bar's end. */
function TopRules({ rules }: { rules: { rule: string; hits: number }[] }) {
  const ranked = [...rules].sort((a, b) => b.hits - a.hits)
  const max = ranked[0]?.hits ?? 0
  return (
    <div>
      <h3 className="text-sm font-medium text-muted">Rules that fired most</h3>
      {ranked.length === 0 ? (
        <p className="mt-2 text-sm text-muted">No rule has fired yet.</p>
      ) : (
        <ul className="mt-2 space-y-3">
          {ranked.map((r) => (
            <li key={r.rule} className="grid grid-cols-[10rem_1fr_auto] items-center gap-3 text-sm">
              <span className="text-muted" title={r.rule}>{ruleLabel[r.rule] ?? r.rule}</span>
              <span className="h-3" aria-hidden="true">
                <span className="block h-full rounded-r bg-series-in" style={{ width: `${(r.hits / max) * 100}%` }} />
              </span>
              <span className="font-medium tabular-nums text-ink">{r.hits.toLocaleString('en-IN')}</span>
            </li>
          ))}
        </ul>
      )}
    </div>
  )
}

export function AdminComingSoon({ title, step }: { title: string; step: string }): ReactNode {
  return (
    <section>
      <h1 className="text-2xl font-semibold text-ink">{title}</h1>
      <p className="mt-2 text-muted">This screen arrives in milestone 9, {step}.</p>
    </section>
  )
}
