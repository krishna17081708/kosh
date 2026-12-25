import { tokenStore } from '../auth/tokenStore'
import { apiRequest } from './client'
import { ApiError } from './errors'
import type {
  DashboardSummary,
  MeResponse,
  PageResponse,
  TokenResponse,
  TopUpResponse,
  TransactionType,
  TransactionView,
  TransferResponse,
  UserResponse,
} from './types'

export async function login(email: string, password: string): Promise<void> {
  const token = await apiRequest<TokenResponse>('/api/auth/login', { method: 'POST', body: { email, password } })
  tokenStore.set(token.accessToken)
}

export function register(fullName: string, email: string, password: string): Promise<UserResponse> {
  return apiRequest('/api/auth/register', { method: 'POST', body: { fullName, email, password } })
}

export function logout(): void {
  tokenStore.clear() // stateless JWT: nothing to call on the server; the token simply stops being sent
}

export function getMe(signal?: AbortSignal): Promise<MeResponse> {
  return apiRequest('/api/me', { signal })
}

/** amount: the validated string from parseAmountInput, sent as-is. */
export function topUp(amount: string, idempotencyKey: string): Promise<TopUpResponse> {
  return apiRequest('/api/wallet/topup', { method: 'POST', body: { amount }, idempotencyKey })
}

/**
 * The three outcomes of a transfer as one discriminated union: the `outcome` field tells TypeScript which other
 * fields exist, and a `switch` over it must handle every case. BLOCKED arrives as HTTP 422 but is a final, stored
 * result with a reference (D8), not an error to retry, so it's returned here instead of thrown.
 */
export type TransferOutcome =
  | { outcome: 'COMPLETED'; transfer: TransferResponse }
  | { outcome: 'ON_HOLD'; transfer: TransferResponse }
  | { outcome: 'BLOCKED'; reference: string; message: string }

export async function sendMoney(
  request: { recipientEmail: string; amount: string; note?: string },
  idempotencyKey: string,
): Promise<TransferOutcome> {
  try {
    const transfer = await apiRequest<TransferResponse>('/api/transfers', {
      method: 'POST',
      body: request,
      idempotencyKey,
    })
    return transfer.status === 'PENDING_REVIEW' ? { outcome: 'ON_HOLD', transfer } : { outcome: 'COMPLETED', transfer }
  } catch (error) {
    if (error instanceof ApiError && error.code === 'TRANSFER_BLOCKED' && error.body?.reference) {
      return { outcome: 'BLOCKED', reference: error.body.reference, message: error.message }
    }
    throw error
  }
}

export function getTransactions(
  params: { type?: TransactionType; page?: number; size?: number },
  signal?: AbortSignal,
): Promise<PageResponse<TransactionView>> {
  const query = new URLSearchParams()
  if (params.type) query.set('type', params.type)
  query.set('page', String(params.page ?? 0))
  query.set('size', String(params.size ?? 20))
  return apiRequest(`/api/transactions?${query}`, { signal })
}

export function getTransaction(reference: string, signal?: AbortSignal): Promise<TransactionView> {
  return apiRequest(`/api/transactions/${encodeURIComponent(reference)}`, { signal })
}

export function getDashboard(days = 30, signal?: AbortSignal): Promise<DashboardSummary> {
  return apiRequest(`/api/dashboard/summary?days=${days}`, { signal })
}
