import { QueryClient, QueryClientProvider } from '@tanstack/react-query'
import { render, screen, waitFor } from '@testing-library/react'
import userEvent from '@testing-library/user-event'
import { MemoryRouter } from 'react-router'
import { afterEach, beforeEach, describe, expect, it, vi } from 'vitest'
import { tokenStore } from '../auth/tokenStore'
import { AddMoneyPage } from './AddMoneyPage'
import { SendMoneyPage } from './SendMoneyPage'

function json(status: number, body: unknown): Response {
  return new Response(JSON.stringify(body), { status, headers: { 'Content-Type': 'application/json' } })
}
const transfer = (status: string) => ({
  reference: 'KSH-1', status, amount: 12000, recipientEmail: 'ravi@example.com', note: 'rent', createdAt: '2026-12-25T07:35:00Z',
})

// Each test queues the backend's answers in order; every request is recorded with its Idempotency-Key and body.
let answers: (() => Response | Promise<Response>)[]
const fetchMock = vi.fn<typeof fetch>(async () => {
  const next = answers.shift()
  if (!next) throw new Error('no answer queued')
  return next()
})
const keys = () => fetchMock.mock.calls.map(([, init]) => new Headers(init?.headers).get('Idempotency-Key'))
const bodies = () => fetchMock.mock.calls.map(([, init]) => JSON.parse(String(init?.body)))

function renderPage(page: React.ReactNode) {
  const client = new QueryClient({ defaultOptions: { queries: { retry: false } } })
  return render(
    <QueryClientProvider client={client}>
      <MemoryRouter>{page}</MemoryRouter>
    </QueryClientProvider>,
  )
}

async function fillSend(user: ReturnType<typeof userEvent.setup>, amount = '12000') {
  await user.type(screen.getByLabelText("Recipient's email"), 'ravi@example.com')
  await user.type(screen.getByLabelText('Amount (₹)'), amount)
  await user.type(screen.getByLabelText('Note (optional)'), 'rent')
}

beforeEach(() => {
  vi.stubGlobal('fetch', fetchMock)
  tokenStore.set('token-1')
  answers = []
})
afterEach(() => {
  fetchMock.mockClear()
  vi.unstubAllGlobals()
  tokenStore.clear()
})

describe('Send money', () => {
  it('after an unknown outcome, "Try again" resends the SAME key and body, and the form is locked', async () => {
    const user = userEvent.setup()
    answers = [() => Promise.reject(new TypeError('Failed to fetch')), () => json(201, transfer('COMPLETED'))]
    renderPage(<SendMoneyPage />)
    await fillSend(user)
    await user.click(screen.getByRole('button', { name: 'Send money' }))

    expect(await screen.findByText(/can't tell yet whether this went through/)).toBeInTheDocument()
    expect(screen.getByLabelText('Amount (₹)')).toHaveAttribute('readonly')

    await user.click(screen.getByRole('button', { name: 'Try again' }))
    expect(await screen.findByRole('heading', { name: 'Money sent' })).toHaveFocus()
    expect(keys()).toHaveLength(2)
    expect(keys()[1]).toBe(keys()[0])
    expect(bodies()[1]).toEqual(bodies()[0])
    expect(bodies()[0]).toEqual({ recipientEmail: 'ravi@example.com', amount: '12000', note: 'rent' }) // amount stays a string
  })

  it('a double click sends one request', async () => {
    const user = userEvent.setup()
    let release!: (r: Response) => void
    answers = [() => new Promise<Response>((r) => (release = r))]
    renderPage(<SendMoneyPage />)
    await fillSend(user)
    const button = screen.getByRole('button', { name: 'Send money' })
    await user.dblClick(button)

    expect(await screen.findByRole('button', { name: 'Sending…' })).toBeDisabled()
    release(json(201, transfer('COMPLETED')))
    await screen.findByRole('heading', { name: 'Money sent' })
    expect(fetchMock).toHaveBeenCalledTimes(1)
  })

  it('a final "no" puts the message on the right field, and the next attempt is a new intent with a new key', async () => {
    const user = userEvent.setup()
    answers = [
      () => json(422, { code: 'INSUFFICIENT_BALANCE', message: 'Insufficient balance', timestamp: 't' }),
      () => json(201, transfer('COMPLETED')),
    ]
    renderPage(<SendMoneyPage />)
    await fillSend(user)
    await user.click(screen.getByRole('button', { name: 'Send money' }))
    expect(await screen.findByLabelText('Amount (₹)')).toHaveAccessibleDescription(/Your balance is too low/)

    await user.clear(screen.getByLabelText('Amount (₹)'))
    await user.type(screen.getByLabelText('Amount (₹)'), '100')
    await user.click(screen.getByRole('button', { name: 'Send money' }))
    await screen.findByRole('heading', { name: 'Money sent' })
    expect(keys()[1]).not.toBe(keys()[0])
  })

  it('on hold explains where the money is and what happens next', async () => {
    const user = userEvent.setup()
    answers = [() => json(202, transfer('PENDING_REVIEW'))]
    renderPage(<SendMoneyPage />)
    await fillSend(user)
    await user.click(screen.getByRole('button', { name: 'Send money' }))

    expect(await screen.findByRole('heading', { name: 'Transfer on hold' })).toBeInTheDocument()
    expect(screen.getByText(/not reviewed within 48 hours, it comes back to you/)).toBeInTheDocument()
    expect(screen.getByText('KSH-1')).toBeInTheDocument()
  })

  it('blocked shows the reference and no fraud details', async () => {
    const user = userEvent.setup()
    answers = [() => json(422, { code: 'TRANSFER_BLOCKED', message: 'This transfer can\'t be completed.', reference: 'KSH-9', timestamp: 't' })]
    renderPage(<SendMoneyPage />)
    await fillSend(user, '45000')
    await user.click(screen.getByRole('button', { name: 'Send money' }))

    expect(await screen.findByRole('heading', { name: 'Transfer blocked' })).toBeInTheDocument()
    expect(screen.getByText('KSH-9')).toBeInTheDocument()
    expect(screen.getByText(/No money left your wallet/)).toBeInTheDocument()
    expect(document.body.textContent).not.toMatch(/score|rule|LARGE_AMOUNT/i)
  })

  it('checks the form before calling the server', async () => {
    const user = userEvent.setup()
    renderPage(<SendMoneyPage />)
    await user.type(screen.getByLabelText('Amount (₹)'), '10.555')
    await user.click(screen.getByRole('button', { name: 'Send money' }))

    expect(screen.getByLabelText("Recipient's email")).toHaveFocus()
    expect(screen.getByLabelText('Amount (₹)')).toHaveAccessibleDescription(/at most 2 decimal places/)
    expect(fetchMock).not.toHaveBeenCalled()
  })
})

describe('Add money', () => {
  it('shows the new balance from the server after a top-up', async () => {
    const user = userEvent.setup()
    answers = [() => json(201, { reference: 'KSH-T', amount: 500, balance: 38200, status: 'COMPLETED' })]
    renderPage(<AddMoneyPage />)
    await user.type(screen.getByLabelText('Amount (₹)'), '500')
    await user.click(screen.getByRole('button', { name: 'Add money' }))

    expect(await screen.findByRole('heading', { name: 'Money added' })).toBeInTheDocument()
    expect(screen.getByText('₹38,200.00')).toBeInTheDocument()
    expect(bodies()[0]).toEqual({ amount: '500' })
  })
})

describe('server errors and focus', () => {
  it('moves focus to the field a server error belongs to', async () => {
    const user = userEvent.setup()
    answers = [() => json(422, { code: 'SELF_TRANSFER', message: 'You cannot send money to yourself', timestamp: 't' })]
    renderPage(<SendMoneyPage />)
    await fillSend(user)
    await user.click(screen.getByRole('button', { name: 'Send money' }))

    const email = screen.getByLabelText("Recipient's email")
    await waitFor(() => expect(email).toHaveFocus())
    expect(email).toHaveAccessibleDescription("You can't send money to yourself.")
  })
})
