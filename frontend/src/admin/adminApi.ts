import { apiRequest } from '../api/client'
import type { PageResponse } from '../api/types'
import type {
  AccountStatusResponse, AdminTransaction, AdminUser, FraudStats, HoldResolution, LedgerHealthReport, QueueItem, StatusChange,
} from './types'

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

export function getUsers(page: number, signal?: AbortSignal): Promise<PageResponse<AdminUser>> {
  return apiRequest(`/api/admin/users?page=${page}&size=20`, { signal })
}

/**
 * Freeze and unfreeze are idempotent on the server: freezing a frozen wallet changes nothing and writes no audit row.
 * So, like approve/reject, they need no Idempotency-Key, and retrying after "no answer" is safe.
 */
export function setFrozen(accountId: number, frozen: boolean): Promise<AccountStatusResponse> {
  return apiRequest(`/api/admin/accounts/${accountId}/${frozen ? 'freeze' : 'unfreeze'}`, { method: 'POST' })
}

export function getStatusChanges(accountId: number, signal?: AbortSignal): Promise<StatusChange[]> {
  return apiRequest(`/api/admin/accounts/${accountId}/status-changes`, { signal })
}

export function getAllTransactions(
  params: { status?: AdminTransaction['status']; page: number },
  signal?: AbortSignal,
): Promise<PageResponse<AdminTransaction>> {
  const search = new URLSearchParams({ page: String(params.page), size: '20' })
  if (params.status) search.set('status', params.status)
  return apiRequest(`/api/admin/transactions?${search}`, { signal })
}
