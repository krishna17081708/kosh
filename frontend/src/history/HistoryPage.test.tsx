import { QueryClient, QueryClientProvider } from '@tanstack/react-query'
import { render, screen } from '@testing-library/react'
import userEvent from '@testing-library/user-event'
import { MemoryRouter, useLocation } from 'react-router'
import { afterEach, beforeEach, describe, expect, it, vi } from 'vitest'
import type { TransactionView } from '../api/types'
import { tokenStore } from '../auth/tokenStore'
import { HistoryPage } from './HistoryPage'

function json(status: number, body: unknown): Response {
  return new Response(JSON.stringify(body), { status, headers: { 'Content-Type': 'application/json' } })
}
const row = (reference: string, over: Partial<TransactionView> = {}): TransactionView => ({
  reference, type: 'TRANSFER', direction: 'OUT', status: 'COMPLETED', amount: 100, counterpartyEmail: 'ravi@example.com',
  note: reference, category: 'OTHER', createdAt: '2026-12-25T07:35:00Z', resolvedAt: null, ...over,
})

// A fake paged backend: 25 transfers + 1 top-up, newest first, honouring ?type=&page=&size=.
const all = [row('topup-1', { type: 'TOPUP', direction: 'IN', counterpartyEmail: null, note: null, category: null }),
  ...Array.from({ length: 25 }, (_, i) => row(`t-${i + 1}`))]
const fetchMock = vi.fn<typeof fetch>(async (input) => {
  const url = new URL(String(input), 'http://localhost')
  const type = url.searchParams.get('type')
  const page = Number(url.searchParams.get('page'))
  const size = Number(url.searchParams.get('size'))
  const items = all.filter((t) => !type || t.type === type)
  return json(200, { items: items.slice(page * size, page * size + size), page, size, totalItems: items.length, totalPages: Math.ceil(items.length / size) })
})

function Url() {
  const l = useLocation()
  return <output data-testid="url">{l.pathname + l.search}</output>
}
function renderAt(path: string) {
  const client = new QueryClient({ defaultOptions: { queries: { retry: false } } })
  return render(
    <QueryClientProvider client={client}>
      <MemoryRouter initialEntries={[path]}>
        <HistoryPage />
        <Url />
      </MemoryRouter>
    </QueryClientProvider>,
  )
}

beforeEach(() => {
  vi.stubGlobal('fetch', fetchMock)
  tokenStore.set('token-1')
})
afterEach(() => {
  fetchMock.mockClear()
  vi.unstubAllGlobals()
  tokenStore.clear()
})

describe('HistoryPage', () => {
  it('pages through results, keeping the page in the URL', async () => {
    const user = userEvent.setup()
    renderAt('/history')
    expect(await screen.findByText('Page 1 of 2 · 26 transactions')).toBeInTheDocument()
    expect(screen.getByRole('button', { name: 'Previous' })).toBeDisabled()

    await user.click(screen.getByRole('button', { name: 'Next' }))
    expect(await screen.findByText('Page 2 of 2 · 26 transactions')).toBeInTheDocument()
    expect(screen.getByTestId('url')).toHaveTextContent('/history?page=2')
    expect(screen.getAllByRole('listitem')).toHaveLength(6)
    expect(fetchMock.mock.calls.at(-1)?.[0]).toContain('page=1&size=20') // URL page 2 = API page 1
  })

  it('a filter shows only that type, marks itself pressed and starts again at page 1', async () => {
    const user = userEvent.setup()
    renderAt('/history?page=2')
    await screen.findByText('Page 2 of 2 · 26 transactions')

    await user.click(screen.getByRole('button', { name: 'Added money' }))
    expect(await screen.findByText(/Added money/, { selector: 'p' })).toBeInTheDocument()
    expect(screen.getByRole('button', { name: 'Added money' })).toHaveAttribute('aria-pressed', 'true')
    expect(screen.getByRole('button', { name: 'All' })).toHaveAttribute('aria-pressed', 'false')
    expect(screen.getByTestId('url')).toHaveTextContent('/history?type=TOPUP')
    expect(screen.getAllByRole('listitem')).toHaveLength(1)
    expect(screen.queryByRole('navigation', { name: 'Pages' })).not.toBeInTheDocument()
  })

  it('a page past the end offers a way back instead of a blank card', async () => {
    renderAt('/history?page=9')
    expect(await screen.findByText(/There is nothing on this page/)).toBeInTheDocument()
    await userEvent.setup().click(screen.getByRole('button', { name: 'Go to the first page' }))
    expect(await screen.findByText('Page 1 of 2 · 26 transactions')).toBeInTheDocument()
  })
})
