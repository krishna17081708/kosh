import { QueryClient, QueryClientProvider } from '@tanstack/react-query'
import { render, screen, within } from '@testing-library/react'
import userEvent from '@testing-library/user-event'
import { MemoryRouter } from 'react-router'
import { afterEach, beforeEach, describe, expect, it, vi } from 'vitest'
import App from '../App'
import { AuthProvider } from '../auth/AuthContext'
import { tokenStore } from '../auth/tokenStore'
import type { LedgerHealthReport } from './types'

function json(status: number, body: unknown): Response {
  return new Response(JSON.stringify(body), { status, headers: { 'Content-Type': 'application/json' } })
}

const admin = { id: 1, fullName: 'Kosh Admin', email: 'admin@example.com', role: 'ADMIN', wallet: null }
const user = { id: 7, fullName: 'Asha Rao', email: 'asha@example.com', role: 'USER', wallet: { accountId: 3, balance: 0, status: 'ACTIVE' } }
const healthy: LedgerHealthReport = {
  healthy: true,
  checkedAt: '2026-12-25T09:02:00Z',
  invariants: [
    { name: 'ENTRIES_SUM_TO_ZERO', ok: true, detail: 'all entries sum to 0.00; unbalanced transactions: []' },
    { name: 'BALANCE_EQUALS_ENTRIES', ok: true, detail: 'accounts whose balance differs: []' },
    { name: 'HOLD_EQUALS_PENDING', ok: true, detail: 'HOLD 12000.00, pending 12000.00' },
    { name: 'NO_OVERDUE_HOLDS', ok: true, detail: '0 overdue' },
  ],
}

let me: unknown
let health: () => Response
const fetchMock = vi.fn<typeof fetch>(async (input) => {
  const path = String(input).split('?')[0]
  if (path === '/api/me') return json(200, me)
  if (path === '/api/admin/ledger/health') return health()
  if (path === '/api/admin/fraud/stats')
    return json(200, { decisions: { ALLOW: 40, REVIEW: 3 }, reviewOutcomes: { APPROVED: 1 }, topRules: [{ rule: 'NEW_ACCOUNT', hits: 2 }, { rule: 'NEW_RECIPIENT_LARGE', hits: 5 }] })
  if (path === '/api/dashboard/summary') return json(200, { balance: 0, onHold: 0, days: 30, daily: [], spendingByCategory: [] })
  if (path === '/api/transactions') return json(200, { items: [], page: 0, size: 5, totalItems: 0, totalPages: 0 })
  throw new Error(`unexpected request ${path}`)
})

function renderAt(path: string) {
  const client = new QueryClient({ defaultOptions: { queries: { retry: false } } })
  return render(
    <QueryClientProvider client={client}>
      <MemoryRouter initialEntries={[path]}>
        <AuthProvider>
          <App />
        </AuthProvider>
      </MemoryRouter>
    </QueryClientProvider>,
  )
}

beforeEach(() => {
  vi.stubGlobal('fetch', fetchMock)
  tokenStore.set('token-1')
  me = admin
  health = () => json(200, healthy)
})
afterEach(() => {
  fetchMock.mockClear()
  vi.unstubAllGlobals()
  tokenStore.clear()
})

describe('admin routing', () => {
  it('an admin who opens a user page lands on the admin overview', async () => {
    renderAt('/send')
    expect(await screen.findByRole('heading', { name: 'Overview' })).toBeInTheDocument()
    expect(screen.getByRole('link', { name: 'Overview' })).toHaveAttribute('aria-current', 'page')
  })

  it('a user who opens an admin page lands on their dashboard', async () => {
    me = user
    renderAt('/admin/users')
    expect(await screen.findByRole('heading', { name: 'Balance' })).toBeInTheDocument()
    expect(fetchMock.mock.calls.some(([u]) => String(u).startsWith('/api/admin'))).toBe(false) // never even asked
  })
})

describe('OverviewPage', () => {
  it('shows the verdict with the time it was true, each check, decision counts and ranked rules', async () => {
    renderAt('/admin')
    const verdict = await screen.findByText('All 4 checks passed')
    expect(verdict.parentElement).toHaveTextContent('All 4 checks passed at 25 Dec, 02:32 pm.')
    expect(screen.getAllByText('Passed')).toHaveLength(4)

    expect(await screen.findByText('Held for review')).toBeInTheDocument()
    const blocked = screen.getByText('Blocked').closest('div')!
    expect(within(blocked).getByText('0')).toBeInTheDocument() // missing from the map → 0, not blank
    const rules = screen.getByText('Rules that fired most').parentElement!
    expect(within(rules).getAllByRole('listitem').map((li) => li.textContent)).toEqual(['Large, new recipient5', 'New account2'])
  })

  it('a failed check says so loudly and tells the admin what to do', async () => {
    health = () =>
      json(200, { ...healthy, healthy: false, invariants: [{ ...healthy.invariants[0] }, { name: 'BALANCE_EQUALS_ENTRIES', ok: false, detail: 'accounts whose balance differs: [42]' }] })
    renderAt('/admin')
    expect(await screen.findByText('At least one check failed')).toBeInTheDocument()
    expect(screen.getByText(/Stop and investigate before resolving holds/)).toBeInTheDocument()
    expect(screen.getByText(/\[42\]/)).toBeInTheDocument()
  })

  it('"Run check again" runs a new check and shows its new time', async () => {
    renderAt('/admin')
    await screen.findByText('All 4 checks passed')
    health = () => json(200, { ...healthy, checkedAt: '2026-12-25T09:10:00Z' })
    await userEvent.setup().click(screen.getByRole('button', { name: 'Run check again' }))
    expect(await screen.findByText(/02:40 pm/)).toBeInTheDocument()
  })

  it('a failed request is not reported as a failed ledger', async () => {
    health = () => json(500, { code: 'INTERNAL_ERROR', message: 'x', timestamp: 't' })
    renderAt('/admin')
    expect(await screen.findByText(/says nothing about the ledger itself/)).toBeInTheDocument()
    expect(screen.queryByText('At least one check failed')).not.toBeInTheDocument()
  })
})
