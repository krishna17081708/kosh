import { useQuery } from '@tanstack/react-query'
import type { ReactNode } from 'react'
import { Link } from 'react-router'
import { getDashboard, getTransactions } from '../api/endpoints'
import { queryKeys } from '../api/queryClient'
import { useAuth } from '../auth/AuthContext'
import { formatRupees } from '../lib/money'
import { TransactionList } from '../transactions/TransactionList'
import { Alert } from '../ui/Alert'
import { Button } from '../ui/Button'
import { CategoryBars } from './CategoryBars'
import { InOutChart } from './InOutChart'

const DAYS = 30

/**
 * The dashboard reads two independent queries. Each card shows its own loading, empty and error state, so a slow
 * history never hides the balance, and one failure doesn't blank the whole page.
 */
export function DashboardPage() {
  const { auth } = useAuth()
  const summary = useQuery({ queryKey: queryKeys.dashboard(DAYS), queryFn: ({ signal }) => getDashboard(DAYS, signal) })
  const recent = useQuery({
    queryKey: queryKeys.transactions({ page: 0, size: 5 }),
    queryFn: ({ signal }) => getTransactions({ page: 0, size: 5 }, signal),
  })
  const frozen = auth.status === 'signed-in' && auth.me.wallet?.status === 'FROZEN'

  return (
    <div className="space-y-6">
      <h1 className="sr-only">Dashboard</h1>
      {frozen && (
        <Alert tone="info">Your wallet is frozen, so you can't send or add money right now. Your balance is safe.</Alert>
      )}

      <section aria-labelledby="balance-heading" className="rounded-card bg-surface p-6 shadow-card">
        <div className="flex flex-wrap items-end justify-between gap-6">
          <div>
            <h2 id="balance-heading" className="text-sm font-medium text-muted">
              Balance
            </h2>
            <Loadable query={summary} fallbackHeight="h-14">
              {(s) => (
                <>
                  <p className="mt-1 text-5xl font-semibold tracking-tight text-ink">{formatRupees(s.balance)}</p>
                  <p className="mt-2 text-sm text-muted">
                    On hold for review: <span className="font-medium tabular-nums text-ink">{formatRupees(s.onHold)}</span>
                  </p>
                </>
              )}
            </Loadable>
          </div>
          {!frozen && (
            <div className="flex gap-3">
              <Link to="/send" className={actionClass('primary')}>
                Send money
              </Link>
              <Link to="/add-money" className={actionClass('secondary')}>
                Add money
              </Link>
            </div>
          )}
        </div>
      </section>

      <div className="grid gap-6 lg:grid-cols-[3fr_2fr]">
        <Card title="Money in and out" subtitle={`Last ${DAYS} days`}>
          <Loadable query={summary} fallbackHeight="h-64">
            {(s) => <InOutChart daily={s.daily} />}
          </Loadable>
        </Card>
        <Card title="Spending by category" subtitle={`Last ${DAYS} days`}>
          <Loadable query={summary} fallbackHeight="h-64">
            {(s) => <CategoryBars items={s.spendingByCategory} />}
          </Loadable>
        </Card>
      </div>

      <Card
        title="Recent transactions"
        action={
          <Link to="/history" className="text-sm font-medium text-accent underline underline-offset-2 hover:text-accent-hover">
            View all
          </Link>
        }
      >
        <Loadable query={recent} fallbackHeight="h-40">
          {(page) =>
            page.items.length === 0 ? (
              <p className="py-8 text-center text-muted">
                No transactions yet. <Link to="/add-money" className="text-accent underline underline-offset-2">Add money</Link> to get started.
              </p>
            ) : (
              <TransactionList items={page.items} />
            )
          }
        </Loadable>
      </Card>
    </div>
  )
}

function Card({ title, subtitle, action, children }: { title: string; subtitle?: string; action?: ReactNode; children: ReactNode }) {
  return (
    <section className="rounded-card bg-surface p-6 shadow-card" aria-label={title}>
      <div className="mb-4 flex items-baseline justify-between gap-4">
        <h2 className="font-semibold text-ink">
          {title}
          {subtitle && <span className="ml-2 text-sm font-normal text-muted">{subtitle}</span>}
        </h2>
        {action}
      </div>
      {children}
    </section>
  )
}

/** One place for the three non-data states, so every card handles them the same way. */
function Loadable<T>({
  query,
  fallbackHeight,
  children,
}: {
  query: { data: T | undefined; isPending: boolean; isError: boolean; refetch: () => unknown }
  fallbackHeight: string
  children: (data: T) => ReactNode
}) {
  if (query.isPending) {
    // Reserve roughly the final height so the page doesn't jump when data arrives.
    return (
      <p role="status" className={`${fallbackHeight} grid place-items-center text-sm text-muted`}>
        Loading…
      </p>
    )
  }
  if (query.isError || query.data === undefined) {
    return (
      <div className="space-y-3">
        <Alert>This couldn't be loaded. Check your connection and try again.</Alert>
        <Button variant="secondary" onClick={() => query.refetch()}>
          Try again
        </Button>
      </div>
    )
  }
  return children(query.data)
}

function actionClass(variant: 'primary' | 'secondary'): string {
  const base = 'inline-flex items-center rounded-control px-4 py-2 text-sm font-medium transition-colors duration-150'
  return variant === 'primary'
    ? `${base} bg-accent text-white hover:bg-accent-hover`
    : `${base} border border-control bg-surface text-ink hover:bg-neutral-tint`
}
