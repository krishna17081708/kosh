import { QueryClient, QueryClientProvider } from '@tanstack/react-query'
import { act, renderHook, waitFor } from '@testing-library/react'
import type { ReactNode } from 'react'
import { describe, expect, it, vi } from 'vitest'
import { useMoneyIntent } from './useMoneyIntent'

const wrapper = ({ children }: { children: ReactNode }) => (
  <QueryClientProvider client={new QueryClient()}>{children}</QueryClientProvider>
)

describe('useMoneyIntent', () => {
  it('two submits in the same tick (before any re-render) send one request', async () => {
    // A button can't be disabled between two events React handles in one batch; only the ref guard stops this.
    const run = vi.fn(async (body: string) => body)
    const { result } = renderHook(() => useMoneyIntent(run), { wrapper })

    act(() => {
      result.current.submit('500')
      result.current.submit('500')
    })
    await waitFor(() => expect(result.current.result).toBe('500'))
    expect(run).toHaveBeenCalledTimes(1)
  })
})
