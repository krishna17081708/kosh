import { apiRequest } from '../api/client'
import type { PageResponse } from '../api/types'
import type { FraudStats, HoldResolution, LedgerHealthReport, QueueItem } from './types'

export function getFraudStats(signal?: AbortSignal): Promise<FraudStats> {
  return apiRequest('/api/admin/fraud/stats', { signal })
}

export function getLedgerHealth(signal?: AbortSignal): Promise<LedgerHealthReport> {
  return apiRequest('/api/admin/ledger/health', { signal })
}

export function getReviewQueue(page: number, signal?: AbortSignal): Promise<PageResponse<QueueItem>> {
  return apiRequest(`/api/admin/fraud/queue?page=${page}&size=20`, { signal })
}

/**
 * No Idempotency-Key here, on purpose: resolving a hold is naturally idempotent. The server locks the transfer row and
 * accepts a decision only while it is PENDING_REVIEW, so a repeat (a retry, a double click, a second admin) gets
 * 409 ALREADY_RESOLVED instead of moving the money twice (D3).
 */
export function resolveHold(reference: string, decision: 'approve' | 'reject'): Promise<HoldResolution> {
  return apiRequest(`/api/admin/fraud/${encodeURIComponent(reference)}/${decision}`, { method: 'POST' })
}
