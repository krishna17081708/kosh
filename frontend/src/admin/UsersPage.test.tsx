import { QueryClient, QueryClientProvider } from '@tanstack/react-query'
import { render, screen, waitFor, within } from '@testing-library/react'
import userEvent from '@testing-library/user-event'
import { afterEach, beforeEach, describe, expect, it, vi } from 'vitest'
import { AuthProvider } from '../auth/AuthContext'
import { tokenStore } from '../auth/tokenStore'
import type { AdminUser, StatusChange } from './types'
import { UsersPage } from './UsersPage'

function json(status: number, body: unknown): Response {
  return new Response(JSON.stringify(body), { status, headers: { 'Content-Type': 'application/json' } })
}
const ADMIN_ID = 1
const admin: AdminUser = {
  id: ADMIN_ID, fullName: 'Kosh Admin', email: 'admin@kosh.test', role: 'ADMIN', createdAt: '2026-12-20T10:00:00Z',
  walletId: null, balance: null, walletStatus: null,
}
let ravi: AdminUser
let changes: StatusChange[]
let freezeAnswer: () => Response

const fetchMock = vi.fn<typeof fetch>(async (input, init) => {
  const url = String(input)
  if (url === '/api/me') return json(200, { id: ADMIN_ID, fullName: 'Kosh Admin', email: 'admin@kosh.test', role: 'ADMIN', wallet: null })
  if (url.startsWith('/api/admin/users')) return json(200, { items: [ravi, admin], page: 0, size: 20, totalItems: 2, totalPages: 1 })
  if (url === '/api/admin/accounts/42/status-changes') return json(200, changes)
  if (url === '/api/admin/accounts/42/freeze' && init?.method === 'POST') return freezeAnswer()
  throw new Error(`unexpected request ${url}`)
})
const posts = () => fetchMock.mock.calls.filter(([, init]) => init?.method === 'POST').map(([u]) => String(u))

function renderPage() {
  const client = new QueryClient({ defaultOptions: { queries: { retry: false } } })
  return render(
    <QueryClientProvider client={client}>
      <AuthProvider>
        <UsersPage />
      </AuthProvider>
    </QueryClientProvider>,
  )
}

beforeEach(() => {
  vi.stubGlobal('fetch', fetchMock)
  tokenStore.set('admin-token')
  ravi = {
    id: 7, fullName: 'Ravi Kumar', email: 'ravi@example.com', role: 'USER', createdAt: '2026-12-24T09:00:00Z',
    walletId: 42, balance: 1500.5, walletStatus: 'ACTIVE',
  }
  changes = []
  // The server's real behaviour: the wallet becomes FROZEN and an audit row with the acting admin is written.
  freezeAnswer = () => {
    ravi = { ...ravi, walletStatus: 'FROZEN' }
    changes = [{ oldStatus: 'ACTIVE', newStatus: 'FROZEN', changedBy: ADMIN_ID, changedAt: '2026-12-25T10:00:00Z' }]
    return json(200, { accountId: 42, userId: 7, status: 'FROZEN' })
  }
})
afterEach(() => {
  fetchMock.mockClear()
  vi.unstubAllGlobals()
  tokenStore.clear()
})

describe('UsersPage', () => {
  it('lists users with their wallet; an admin has no wallet and nothing to manage', async () => {
    renderPage()
    const raviRow = (await screen.findByText('ravi@example.com')).closest('tr')!
    expect(within(raviRow).getByText('Active')).toBeInTheDocument()
    expect(within(raviRow).getByText('₹1,500.50')).toBeInTheDocument()
    const adminRow = screen.getByText('admin@kosh.test').closest('tr')!
    expect(within(adminRow).getByText('Admin, no wallet')).toBeInTheDocument()
    expect(within(adminRow).queryByRole('button')).not.toBeInTheDocument()
  })

  it('freezes only after confirmation, then shows the new status and who did it', async () => {
    const user = userEvent.setup()
    renderPage()
    await user.click(await screen.findByRole('button', { name: 'Manage ravi@example.com' }))
    expect(await screen.findByText('Never frozen.')).toBeInTheDocument()

    await user.click(screen.getByRole('button', { name: 'Freeze…' }))
    expect(screen.getByText(/won't be able to send, receive or add money/)).toBeInTheDocument()
    expect(screen.getByRole('button', { name: 'Yes, freeze' })).toHaveFocus()
    expect(posts()).toEqual([]) // nothing sent before "Yes"

    await user.click(screen.getByRole('button', { name: 'Yes, freeze' }))
    expect(await screen.findByText("ravi@example.com's wallet is frozen.")).toBeInTheDocument()
    expect(posts()).toEqual(['/api/admin/accounts/42/freeze'])
    // Refetched from the server, not set locally: the row and the audit trail both show the change.
    const panel = screen.getByRole('region', { name: 'Ravi Kumar' })
    await waitFor(() => expect(within(panel).getByText(/Frozen by admin #1 \(you\)/)).toBeInTheDocument())
    expect(within(screen.getByText('ravi@example.com', { selector: 'span' }).closest('tr')!).getByText('Frozen')).toBeInTheDocument()
    expect(within(panel).getByRole('button', { name: 'Unfreeze…' })).toBeInTheDocument()
  })

  it('cancel sends nothing and returns focus to the button that opened it', async () => {
    const user = userEvent.setup()
    renderPage()
    await user.click(await screen.findByRole('button', { name: 'Manage ravi@example.com' }))
    await user.click(await screen.findByRole('button', { name: 'Freeze…' }))
    await user.click(screen.getByRole('button', { name: 'Cancel' }))
    expect(screen.getByRole('button', { name: 'Freeze…' })).toHaveFocus()
    expect(posts()).toEqual([])
  })

  it('no answer from the server: says the outcome is unknown and that trying again is safe', async () => {
    freezeAnswer = () => json(503, { code: 'UNAVAILABLE', message: 'down' })
    const user = userEvent.setup()
    renderPage()
    await user.click(await screen.findByRole('button', { name: 'Manage ravi@example.com' }))
    await user.click(await screen.findByRole('button', { name: 'Freeze…' }))
    await user.click(screen.getByRole('button', { name: 'Yes, freeze' }))
    expect(await screen.findByText(/can't tell whether the change was saved. Trying again is safe/)).toBeInTheDocument()
    expect(screen.queryByText(/wallet is frozen/)).not.toBeInTheDocument()
  })
})
