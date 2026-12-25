import { QueryClient, QueryClientProvider } from '@tanstack/react-query'
import { render, screen, waitFor } from '@testing-library/react'
import userEvent from '@testing-library/user-event'
import { afterEach, beforeEach, describe, expect, it, vi } from 'vitest'
import { tokenStore } from '../auth/tokenStore'
import { ReviewQueuePage } from './ReviewQueuePage'
import type { QueueItem } from './types'

function json(status: number, body: unknown): Response {
  return new Response(JSON.stringify(body), { status, headers: { 'Content-Type': 'application/json' } })
}
const hold: QueueItem = {
  reference: 'KSH-H1', amount: 12000, from: 'asha@example.com', to: 'ravi@example.com', note: 'rent',
  createdAt: '2026-12-25T08:35:00Z', expiresAt: '2026-12-27T08:35:00Z', score: 45,
  triggeredRules: [
    { rule: 'NEW_RECIPIENT_LARGE', points: 25, detail: 'First transfer to this recipient, over ₹10,000' },
    { rule: 'NEW_ACCOUNT', points: 20, detail: 'Account younger than 24 h' },
  ],
}
const page = (items: QueueItem[]) => ({ items, page: 0, size: 20, totalItems: items.length, totalPages: items.length ? 1 : 0 })

let queueItems: QueueItem[]
let decide: () => Response | Promise<Response>
const fetchMock = vi.fn<typeof fetch>(async (input, init) => {
  const url = String(input)
  if (url.startsWith('/api/admin/fraud/queue')) return json(200, page(queueItems))
  if (init?.method === 'POST') return decide()
  throw new Error(`unexpected request ${url}`)
})
const posts = () => fetchMock.mock.calls.filter(([, init]) => init?.method === 'POST').map(([u]) => String(u))

function renderPage() {
  const client = new QueryClient({ defaultOptions: { queries: { retry: false } } })
  return render(
    <QueryClientProvider client={client}>
      <ReviewQueuePage />
    </QueryClientProvider>,
  )
}

beforeEach(() => {
  vi.stubGlobal('fetch', fetchMock)
  tokenStore.set('admin-token')
  queueItems = [hold]
})
afterEach(() => {
  fetchMock.mockClear()
  vi.unstubAllGlobals()
  tokenStore.clear()
})

describe('ReviewQueuePage', () => {
  it('shows why a transfer was held: score, each rule with points and detail', async () => {
    renderPage()
    expect(await screen.findByRole('heading', { name: '₹12,000.00' })).toBeInTheDocument()
    expect(screen.getByText('45')).toBeInTheDocument()
    expect(screen.getByRole('cell', { name: 'Large, new recipient' })).toBeInTheDocument()
    expect(screen.getByRole('cell', { name: 'Account younger than 24 h' })).toBeInTheDocument()
    expect(screen.getByText(/refunded automatically in/)).toBeInTheDocument()
  })

  it('approve asks first, sends one request only after "Yes", then refreshes the queue from the server', async () => {
    const user = userEvent.setup()
    decide = () => {
      queueItems = [] // the server has resolved it
      return json(200, { reference: 'KSH-H1', status: 'COMPLETED', outcome: 'APPROVED', settlementReference: 'KSH-S1', resolvedAt: 't' })
    }
    renderPage()
    await user.click(await screen.findByRole('button', { name: 'Approve…' }))
    expect(screen.getByText("Deliver ₹12,000.00 to ravi@example.com? This can't be undone.")).toBeInTheDocument()
    expect(screen.getByRole('button', { name: 'Yes, approve' })).toHaveFocus()
    expect(posts()).toHaveLength(0) // nothing sent yet

    await user.click(screen.getByRole('button', { name: 'Yes, approve' }))
    expect(await screen.findByText(/Approved: ₹12,000.00 delivered to ravi@example.com. Settlement KSH-S1./)).toBeInTheDocument()
    expect(await screen.findByText('Nothing is waiting for review.')).toBeInTheDocument()
    expect(posts()).toEqual(['/api/admin/fraud/KSH-H1/approve'])
  })

  it('cancel sends nothing and returns focus to the button that opened the question', async () => {
    const user = userEvent.setup()
    renderPage()
    await user.click(await screen.findByRole('button', { name: 'Reject…' }))
    await user.click(screen.getByRole('button', { name: 'Cancel' }))
    expect(screen.getByRole('button', { name: 'Reject…' })).toHaveFocus()
    expect(posts()).toHaveLength(0)
  })

  it('409 ALREADY_RESOLVED (another admin won) is explained and the queue refreshed', async () => {
    const user = userEvent.setup()
    decide = () => {
      queueItems = []
      return json(409, { code: 'ALREADY_RESOLVED', message: 'This transfer is not waiting for review (status COMPLETED)', timestamp: 't' })
    }
    renderPage()
    await user.click(await screen.findByRole('button', { name: 'Reject…' }))
    await user.click(screen.getByRole('button', { name: 'Yes, reject' }))
    expect(await screen.findByText(/KSH-H1 was already resolved, so nothing changed/)).toBeInTheDocument()
    expect(await screen.findByText('Nothing is waiting for review.')).toBeInTheDocument()
  })

  it('a frozen receiver: approve is refused with the reason, and the hold stays in the queue', async () => {
    const user = userEvent.setup()
    decide = () => json(422, { code: 'RECEIVER_NOT_ACTIVE', message: 'x', timestamp: 't' })
    renderPage()
    await user.click(await screen.findByRole('button', { name: 'Approve…' }))
    await user.click(screen.getByRole('button', { name: 'Yes, approve' }))
    expect(await screen.findByRole('alert')).toHaveTextContent("It can only be rejected.")
    expect(screen.getByRole('heading', { name: '₹12,000.00' })).toBeInTheDocument()
  })

  it('no answer: says the outcome is unknown and that trying again is safe', async () => {
    const user = userEvent.setup()
    decide = () => Promise.reject(new TypeError('Failed to fetch'))
    renderPage()
    await user.click(await screen.findByRole('button', { name: 'Approve…' }))
    await user.click(screen.getByRole('button', { name: 'Yes, approve' }))
    await waitFor(() => expect(screen.getByRole('alert')).toHaveTextContent(/can't tell whether the decision was saved/))
    expect(screen.getByRole('button', { name: 'Approve…' })).toBeInTheDocument()
  })
})
