import type { TransactionStatus } from '../api/types'
import { statusLabel } from '../lib/format'

const tone: Record<TransactionStatus, string> = {
  COMPLETED: 'bg-success-tint text-success',
  PENDING_REVIEW: 'bg-hold-tint text-hold',
  BLOCKED: 'bg-danger-tint text-danger',
  REJECTED: 'bg-neutral-tint text-neutral',
}

/** A status is a word first; the colour only repeats it (WCAG 1.4.1: never colour alone). */
export function StatusBadge({ status }: { status: TransactionStatus }) {
  return (
    <span className={`inline-block rounded-full px-2.5 py-0.5 text-xs font-medium whitespace-nowrap ${tone[status]}`}>
      {statusLabel[status]}
    </span>
  )
}
