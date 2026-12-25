import { afterEach, beforeEach, describe, expect, it, vi } from 'vitest'
import { tokenStore } from '../auth/tokenStore'
import { apiRequest } from './client'
import { sendMoney } from './endpoints'
import { ApiError } from './errors'

function jsonResponse(status: number, body: unknown): Response {
  return new Response(JSON.stringify(body), { status, headers: { 'Content-Type': 'application/json' } })
}

const fetchMock = vi.fn<typeof fetch>()

beforeEach(() => {
  vi.stubGlobal('fetch', fetchMock)
  tokenStore.clear()
})

afterEach(() => {
  fetchMock.mockReset()
  vi.unstubAllGlobals()
})

describe('apiRequest', () => {
  it('sends the token, the Idempotency-Key and a JSON body', async () => {
    tokenStore.set('abc.def.ghi')
    fetchMock.mockResolvedValue(jsonResponse(201, { reference: 'KSH-1' }))

    await apiRequest('/api/wallet/topup', { method: 'POST', body: { amount: '10.10' }, idempotencyKey: 'key-123' })

    const [url, init] = fetchMock.mock.calls[0]
    const headers = init?.headers as Record<string, string>
    expect(url).toBe('/api/wallet/topup')
    expect(headers.Authorization).toBe('Bearer abc.def.ghi')
    expect(headers['Idempotency-Key']).toBe('key-123')
    expect(init?.body).toBe('{"amount":"10.10"}') // the amount stays a string end to end
  })

  it('turns an error body into an ApiError with the backend code', async () => {
    fetchMock.mockResolvedValue(jsonResponse(422, { code: 'INSUFFICIENT_BALANCE', message: 'Insufficient balance', timestamp: 't' }))

    const error: unknown = await apiRequest('/api/transfers', { method: 'POST', body: {} }).catch((e: unknown) => e)

    // A caught value is `unknown` in TypeScript: prove its type before reading fields.
    if (!(error instanceof ApiError)) throw new Error('expected an ApiError')
    expect(error.status).toBe(422)
    expect(error.code).toBe('INSUFFICIENT_BALANCE')
    expect(error.isClientError).toBe(true)
  })

  it('signs out when a request WITH a token gets 401', async () => {
    tokenStore.set('expired.token.value')
    const seen: (string | null)[] = []
    const unsubscribe = tokenStore.subscribe((t) => seen.push(t))
    fetchMock.mockResolvedValue(jsonResponse(401, { code: 'UNAUTHORIZED', message: 'Missing or invalid token', timestamp: 't' }))

    await expect(apiRequest('/api/me')).rejects.toBeInstanceOf(ApiError)

    expect(tokenStore.get()).toBeNull()
    expect(seen).toEqual([null])
    unsubscribe()
  })

  it('does not sign out on a 401 without a token (a failed login)', async () => {
    const listener = vi.fn()
    const unsubscribe = tokenStore.subscribe(listener)
    fetchMock.mockResolvedValue(jsonResponse(401, { code: 'INVALID_CREDENTIALS', message: 'Invalid email or password', timestamp: 't' }))

    await expect(apiRequest('/api/auth/login', { method: 'POST', body: {} })).rejects.toMatchObject({ code: 'INVALID_CREDENTIALS' })
    expect(listener).not.toHaveBeenCalled()
    unsubscribe()
  })

  it('reports a network failure as status 0, NETWORK_ERROR', async () => {
    fetchMock.mockRejectedValue(new TypeError('Failed to fetch'))
    await expect(apiRequest('/api/me')).rejects.toMatchObject({ status: 0, code: 'NETWORK_ERROR' })
  })
})

describe('sendMoney', () => {
  const transfer = { reference: 'KSH-9', amount: 12000, recipientEmail: 'r@example.com', note: null, createdAt: 't' }

  it('maps 201 COMPLETED and 202 PENDING_REVIEW to their outcomes', async () => {
    fetchMock.mockResolvedValueOnce(jsonResponse(201, { ...transfer, status: 'COMPLETED' }))
    fetchMock.mockResolvedValueOnce(jsonResponse(202, { ...transfer, status: 'PENDING_REVIEW' }))

    expect((await sendMoney({ recipientEmail: 'r@example.com', amount: '300' }, 'k1')).outcome).toBe('COMPLETED')
    expect((await sendMoney({ recipientEmail: 'r@example.com', amount: '12000' }, 'k2')).outcome).toBe('ON_HOLD')
  })

  it('returns BLOCKED with its reference instead of throwing (D8)', async () => {
    fetchMock.mockResolvedValue(
      jsonResponse(422, { code: 'TRANSFER_BLOCKED', message: "This transfer can't be completed.", reference: 'KSH-B', timestamp: 't' }),
    )
    expect(await sendMoney({ recipientEmail: 'r@example.com', amount: '30000' }, 'k3')).toEqual({
      outcome: 'BLOCKED',
      reference: 'KSH-B',
      message: "This transfer can't be completed.",
    })
  })
})
