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

export interface QueueItem {
  reference: string
  amount: number
  from: string // sender's email
  to: string // receiver's email
  note: string | null
  createdAt: string
  expiresAt: string // when the expiry job refunds it if nobody decides
  score: number
  triggeredRules: { rule: string; points: number; detail: string }[]
}

export interface HoldResolution {
  reference: string
  status: 'COMPLETED' | 'REJECTED'
  outcome: ReviewOutcome
  settlementReference: string
  resolvedAt: string
}

/** GET /api/admin/users rows. Never a password hash. wallet* fields are null for admins (D15). */
export interface AdminUser {
  id: number
  fullName: string
  email: string
  role: 'USER' | 'ADMIN'
  createdAt: string
  walletId: number | null
  balance: number | null
  walletStatus: 'ACTIVE' | 'FROZEN' | null
}

export interface AccountStatusResponse {
  accountId: number
  userId: number
  status: 'ACTIVE' | 'FROZEN'
}

/** One row of the freeze audit trail: who changed it and when (non-repudiation). */
export interface StatusChange {
  oldStatus: 'ACTIVE' | 'FROZEN'
  newStatus: 'ACTIVE' | 'FROZEN'
  changedBy: number // the admin's user id, taken from the verified token on the server
  changedAt: string
}

/** GET /api/admin/transactions rows: every transaction, both sides named (an email, or a system account's type). */
export interface AdminTransaction {
  reference: string
  type: 'TOPUP' | 'TRANSFER' | 'HOLD_RELEASE' | 'HOLD_REFUND'
  status: 'COMPLETED' | 'PENDING_REVIEW' | 'BLOCKED' | 'REJECTED'
  amount: number
  from: string | null
  to: string | null
  note: string | null
  category: string | null
  createdAt: string
  resolvedAt: string | null
}
