import { apiRequest } from '../api/client'
import type { FraudStats, LedgerHealthReport } from './types'

export function getFraudStats(signal?: AbortSignal): Promise<FraudStats> {
  return apiRequest('/api/admin/fraud/stats', { signal })
}

export function getLedgerHealth(signal?: AbortSignal): Promise<LedgerHealthReport> {
  return apiRequest('/api/admin/ledger/health', { signal })
}
