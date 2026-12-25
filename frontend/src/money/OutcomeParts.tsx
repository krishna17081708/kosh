import { useEffect, useRef, type ReactNode } from 'react'
import { Link } from 'react-router'
import { Alert } from '../ui/Alert'
import { Button } from '../ui/Button'

/**
 * The answer to a money action. Focus moves to its heading when it appears, so keyboard and screen-reader users land
 * on the result instead of a form that no longer exists.
 */
export function ResultPanel({ title, badge, children, actions }: { title: string; badge?: ReactNode; children: ReactNode; actions: ReactNode }) {
  const heading = useRef<HTMLHeadingElement>(null)
  useEffect(() => heading.current?.focus(), [])
  return (
    <section className="rounded-card bg-surface p-6 shadow-card">
      <div className="flex flex-wrap items-center gap-3">
        <h1 ref={heading} tabIndex={-1} className="text-xl font-semibold text-ink">
          {title}
        </h1>
        {badge}
      </div>
      <div className="mt-3 space-y-2 text-ink">{children}</div>
      <div className="mt-6 flex flex-wrap gap-3">{actions}</div>
    </section>
  )
}

export function Reference({ value }: { value: string }) {
  return (
    <p className="text-sm text-muted">
      Reference <span className="font-medium text-ink select-all">{value}</span>
    </p>
  )
}

/**
 * No HTTP answer (or a 5xx): the money may or may not have moved. The only safe next step is the SAME request with
 * the SAME key, so the form stays locked and "Try again" is the main action. Editing would start a new intent and
 * could pay twice.
 */
export function UnknownOutcome({ onRetry, retrying }: { onRetry: () => void; retrying: boolean }) {
  return (
    <div className="space-y-3">
      <Alert>
        We didn't get an answer, so we can't tell yet whether this went through. Try again: it's safe, and it won't
        happen twice.
      </Alert>
      <div className="flex flex-wrap items-center gap-4">
        <Button onClick={onRetry} loading={retrying} loadingText="Checking…">
          Try again
        </Button>
        <Link to="/history" className="text-sm font-medium text-accent underline underline-offset-2">
          Check your history
        </Link>
      </div>
    </div>
  )
}
