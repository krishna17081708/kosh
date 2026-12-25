import { QueryClient, QueryClientProvider } from '@tanstack/react-query'
import { render, screen, within } from '@testing-library/react'
import userEvent from '@testing-library/user-event'
import { MemoryRouter, Route, Routes, useLocation } from 'react-router'
import { afterEach, beforeEach, describe, expect, it, vi } from 'vitest'
import { tokenStore } from '../auth/tokenStore'
import { AllTransactionsPage } from './AllTransactionsPage'
import type { AdminTransaction } from './types'

function json(status: number, body: unknown): Response {
  return new Response(JSON.stringify(body), { status, headers: { 'Content-Type': 'application/json' } })
}
const tx = (over: Partial<AdminTransaction>): AdminTransaction => ({
  reference: 'KSH-1', type: 'TRANSFER', status: 'COMPLETED', amount: 300, from: 'asha@example.com', to: 'ravi@example.com',
  note: null, category: null, createdAt: '2026-12-25T08:00:00Z', resolvedAt: null, ...over,
})
const rows: AdminTransaction[] = [
  tx({ reference: 'KSH-HOLD', status: 'PENDING_REVIEW', amount: 12000, note: 'rent' }),
  tx({ reference: 'KSH-BLOCK', status: 'BLOCKED', amount: 25000, to: 'mule@example.com' }),
  tx({ reference: 'KSH-REL', type: 'HOLD_RELEASE', from: 'SYSTEM_HOLD', amount: 12000 }),
  tx({ reference: 'KSH-TOP', type: 'TOPUP', from: 'SYSTEM_FUNDING', to: 'asha@example.com', amount: 50000 }),
]

let totalPages: number
const fetchMock = vi.fn<typeof fetch>(async (input) => {
  const url = new URL(String(input), 'http://localhost')
  if (url.pathname !== '/api/admin/transactions') throw new Error(`unexpected request ${url}`)
  const status = url.searchParams.get('status')
  const items = status ? rows.filter((r) => r.status === status) : rows
  return json(200, { items, page: Number(url.searchParams.get('page')), size: 20, totalItems: items.length, totalPages })
})
const requested = () => fetchMock.mock.calls.map(([u]) => String(u))

function Where() {
  const l = useLocation()
  return <p data-testid="where">{l.pathname + l.search}</p>
}
function renderAt(path: string) {
  const client = new QueryClient({ defaultOptions: { queries: { retry: false } } })
  return render(
    <QueryClientProvider client={client}>
      <MemoryRouter initialEntries={[path]}>
        <Routes>
          <Route path="/admin/transactions" element={<><AllTransactionsPage /><Where /></>} />
        </Routes>
      </MemoryRouter>
    </QueryClientProvider>,
  )
}

beforeEach(() => {
  vi.stubGlobal('fetch', fetchMock)
  tokenStore.set('admin-token')
  totalPages = 1
})
afterEach(() => {
  fetchMock.mockClear()
  vi.unstubAllGlobals()
  tokenStore.clear()
})

describe('AllTransactionsPage', () => {
  it('shows everything a user History hides: holds, blocked attempts and settlements, with system accounts named', async () => {
    renderAt('/admin/transactions')
    const hold = (await screen.findByText('KSH-HOLD')).closest('tr')!
    expect(within(hold).getByText('On hold')).toBeInTheDocument()
    expect(within(hold).getByText('“rent”')).toBeInTheDocument()
    expect(within(screen.getByText('KSH-BLOCK').closest('tr')!).getByText('Blocked')).toBeInTheDocument()
    const release = screen.getByText('KSH-REL').closest('tr')!
    expect(within(release).getByText('Hold released')).toBeInTheDocument()
    expect(within(release).getByText(/Hold \(system\)/)).toBeInTheDocument()
    expect(within(screen.getByText('KSH-TOP').closest('tr')!).getByText(/Funding \(system\)/)).toBeInTheDocument()
    // WCAG 2.4.2: the tab and the screen reader name the page, not just "Kosh".
    expect(document.title).toBe('All transactions · Kosh admin')
  })

  it('a status filter goes into the URL and the request, and starts again at page 1', async () => {
    totalPages = 3
    const user = userEvent.setup()
    renderAt('/admin/transactions?page=2')
    await screen.findByText('KSH-HOLD')
    expect(requested().at(-1)).toContain('page=1') // URL page 2 is API page 1 (0-based)

    await user.click(screen.getByRole('button', { name: 'Blocked' }))
    expect(screen.getByTestId('where')).toHaveTextContent('/admin/transactions?status=BLOCKED')
    expect(screen.getByRole('button', { name: 'Blocked' })).toHaveAttribute('aria-pressed', 'true')
    await screen.findByText('KSH-BLOCK')
    expect(screen.queryByText('KSH-HOLD')).not.toBeInTheDocument()
    expect(requested().at(-1)).toMatch(/status=BLOCKED/)
    expect(requested().at(-1)).toMatch(/page=0/)
  })

  it('an unknown status in the URL falls back to All instead of sending it to the server', async () => {
    renderAt('/admin/transactions?status=NOPE')
    await screen.findByText('KSH-HOLD')
    expect(requested().at(-1)).not.toContain('status=')
    expect(screen.getByRole('button', { name: 'All' })).toHaveAttribute('aria-pressed', 'true')
  })
})
