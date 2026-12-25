import { QueryClient, QueryClientProvider } from '@tanstack/react-query'
import { render, screen, within } from '@testing-library/react'
import userEvent from '@testing-library/user-event'
import { MemoryRouter } from 'react-router'
import { afterEach, beforeEach, describe, expect, it, vi } from 'vitest'
import type { DashboardSummary, PageResponse, TransactionView } from '../api/types'
import { AuthProvider } from '../auth/AuthContext'
import { tokenStore } from '../auth/tokenStore'
import { DashboardPage } from './DashboardPage'

function json(status: number, body: unknown): Response {
  return new Response(JSON.stringify(body), { status, headers: { 'Content-Type': 'application/json' } })
}

const me = { id: 7, fullName: 'Asha Rao', email: 'asha@example.com', role: 'USER', wallet: { accountId: 3, balance: 37700, status: 'ACTIVE' } }

function days(values: [number, number][]): DashboardSummary['daily'] {
  return values.map(([moneyIn, moneyOut], i) => ({ date: `2026-12-${String(20 + i).padStart(2, '0')}`, moneyIn, moneyOut }))
}

const summary: DashboardSummary = {
  balance: 37700,
  onHold: 12000,
  days: 30,
  daily: days([[50000, 0], [0, 0.1], [0, 0.2], [0, 299.7]]), // 0.1 + 0.2 must not show as 0.30000000000000004
  spendingByCategory: [
    { category: 'OTHER', amount: 0.3 },
    { category: 'FOOD', amount: 299.7 },
  ],
}

function tx(over: Partial<TransactionView>): TransactionView {
  return {
    reference: Math.random().toString(36), type: 'TRANSFER', direction: 'OUT', status: 'COMPLETED', amount: 300,
    counterpartyEmail: 'ravi@example.com', note: 'lunch', category: 'FOOD', createdAt: '2026-12-25T07:35:00Z',
    resolvedAt: null, ...over,
  }
}

let routes: Record<string, () => Response>
const fetchMock = vi.fn<typeof fetch>(async (input) => {
  const path = String(input).split('?')[0]
  const handler = routes[path]
  if (!handler) throw new Error(`unexpected request ${path}`)
  return handler()
})

function page(items: TransactionView[]): PageResponse<TransactionView> {
  return { items, page: 0, size: 5, totalItems: items.length, totalPages: 1 }
}

function renderDashboard() {
  const client = new QueryClient({ defaultOptions: { queries: { retry: false } } })
  return render(
    <QueryClientProvider client={client}>
      <MemoryRouter>
        <AuthProvider>
          <DashboardPage />
        </AuthProvider>
      </MemoryRouter>
    </QueryClientProvider>,
  )
}

beforeEach(() => {
  vi.stubGlobal('fetch', fetchMock)
  tokenStore.set('token-1')
  routes = {
    '/api/me': () => json(200, me),
    '/api/dashboard/summary': () => json(200, summary),
    '/api/transactions': () =>
      json(200, page([tx({}), tx({ status: 'BLOCKED', amount: 95000, note: null }), tx({ type: 'TOPUP', direction: 'IN', amount: 50000, counterpartyEmail: null, note: null, category: null })])),
  }
})
afterEach(() => {
  fetchMock.mockClear()
  vi.unstubAllGlobals()
  tokenStore.clear()
})

describe('DashboardPage', () => {
  it('shows balance, hold, exact totals, ranked categories and signed recent rows', async () => {
    renderDashboard()

    expect(await screen.findByText('₹37,700.00')).toBeInTheDocument()
    expect(screen.getByText('₹12,000.00')).toBeInTheDocument()

    const totals = screen.getByRole('list', { name: 'Totals' })
    expect(within(totals).getByText('₹300.00')).toBeInTheDocument() // 0.1 + 0.2 + 299.7, added in paise

    const categories = within(screen.getByRole('region', { name: 'Spending by category' })).getAllByRole('listitem')
    expect(categories.map((li) => li.textContent)).toEqual(['Food₹299.70', 'Other₹0.30']) // largest first

    const recent = within(screen.getByRole('region', { name: 'Recent transactions' }))
    expect((await recent.findAllByText('To ravi@example.com')).length).toBe(2)
    const rows = recent.getAllByRole('listitem').map((li) => li.textContent)
    expect(rows[0]).toContain('Completed−₹300.00')
    expect(rows[1]).toContain('Blocked₹95,000.00') // blocked money never left: no minus sign
    expect(rows[2]).toContain('Added money')
    expect(rows[2]).toContain('+₹50,000.00')
  })

  it('reads each day aloud with the arrow keys, the same values the pointer shows', async () => {
    const user = userEvent.setup()
    renderDashboard()
    const chart = await screen.findByRole('group', { name: /Daily money in and out/ })

    chart.focus()
    expect(await screen.findByText('23 Dec: in ₹0.00, out ₹299.70')).toBeInTheDocument()
    await user.keyboard('{Home}')
    expect(screen.getByText('20 Dec: in ₹50,000.00, out ₹0.00')).toBeInTheDocument()
  })

  it('explains empty data instead of drawing an empty chart', async () => {
    routes['/api/dashboard/summary'] = () =>
      json(200, { ...summary, balance: 0, onHold: 0, daily: days([[0, 0]]), spendingByCategory: [] })
    routes['/api/transactions'] = () => json(200, page([]))
    renderDashboard()

    expect(await screen.findByText('No money moved in this period.')).toBeInTheDocument()
    expect(screen.getByText('No spending in this period.')).toBeInTheDocument()
    expect(await screen.findByText(/No transactions yet/)).toBeInTheDocument()
  })

  it('shows an error with a retry when the summary fails, and still shows recent transactions', async () => {
    routes['/api/dashboard/summary'] = () => json(500, { code: 'INTERNAL_ERROR', message: 'Unexpected error', timestamp: 't' })
    renderDashboard()

    expect((await screen.findAllByRole('alert')).length).toBe(3) // balance, chart, categories
    expect((await screen.findAllByText('To ravi@example.com')).length).toBe(2)

    routes['/api/dashboard/summary'] = () => json(200, summary)
    await userEvent.setup().click(screen.getAllByRole('button', { name: 'Try again' })[0])
    expect(await screen.findByText('₹37,700.00')).toBeInTheDocument()
  })
})
