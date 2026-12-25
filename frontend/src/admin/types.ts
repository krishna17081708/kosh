// TypeScript mirrors of the admin DTOs (backend/src/main/java/com/kosh/admin, ledger/LedgerHealthService).

export type FraudDecision = 'ALLOW' | 'REVIEW' | 'BLOCK'
export type ReviewOutcome = 'APPROVED' | 'REJECTED' | 'EXPIRED'

/** Java Map<Enum, Long> serialises as an object; a decision with no rows may be missing, so treat missing as 0. */
export interface FraudStats {
  decisions: Partial<Record<FraudDecision, number>>
  reviewOutcomes: Partial<Record<ReviewOutcome, number>>
  topRules: { rule: string; hits: number }[]
}

export interface InvariantResult {
  name: 'ENTRIES_SUM_TO_ZERO' | 'BALANCE_EQUALS_ENTRIES' | 'HOLD_EQUALS_PENDING' | 'NO_OVERDUE_HOLDS'
  ok: boolean
  detail: string
}

export interface LedgerHealthReport {
  healthy: boolean
  invariants: InvariantResult[]
  checkedAt: string
}
