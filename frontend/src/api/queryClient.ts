import { QueryClient } from '@tanstack/react-query'
import { ApiError } from './errors'

/**
 * TanStack Query caches server data (balance, history, dashboard) and refetches it when it may be stale.
 * Retry policy is deliberate:
 *  - queries (GET, safe to repeat): retry network/5xx failures twice; never retry 4xx (the same request fails again);
 *  - mutations (POST, money): NEVER retried automatically. A retry is a user decision, made with the same
 *    Idempotency-Key (see api/idempotency.ts).
 */
export const queryClient = new QueryClient({
  defaultOptions: {
    queries: {
      staleTime: 30_000,
      retry: (failureCount, error) => !(error instanceof ApiError && error.isClientError) && failureCount < 2,
    },
    mutations: {
      retry: false,
    },
  },
})

/** Query keys in one place, so a successful transfer can invalidate exactly the data it changed. */
export const queryKeys = {
  me: ['me'] as const,
  dashboard: (days: number) => ['dashboard', days] as const,
  transactions: (params: object) => ['transactions', params] as const,
  allTransactions: ['transactions'] as const,
  // Admin data lives under its own prefix: a user's cache never holds it, and sign-out clears everything anyway.
  fraudStats: ['admin', 'fraud-stats'] as const,
  ledgerHealth: ['admin', 'ledger-health'] as const,
  reviewQueue: (page: number) => ['admin', 'review-queue', page] as const,
  adminUsers: (page: number) => ['admin', 'users', page] as const,
  statusChanges: (accountId: number) => ['admin', 'status-changes', accountId] as const,
  adminTransactions: (status: string | null, page: number) => ['admin', 'transactions', status, page] as const,
  allAdmin: ['admin'] as const,
}
