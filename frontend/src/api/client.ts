import { tokenStore } from '../auth/tokenStore'
import { ApiError } from './errors'
import type { ApiErrorBody } from './types'

export interface RequestOptions {
  method?: 'GET' | 'POST'
  body?: unknown
  /** Required by the backend on money-moving POSTs. One key per user intent, reused on retry (see idempotency.ts). */
  idempotencyKey?: string
  signal?: AbortSignal
}

/**
 * The only place that calls fetch. Paths are relative ("/api/..."): in development the Vite proxy forwards them to
 * Spring Boot, so the browser sees one origin (no CORS).
 */
export async function apiRequest<T>(path: string, options: RequestOptions = {}): Promise<T> {
  const { method = 'GET', body, idempotencyKey, signal } = options
  const headers: Record<string, string> = { Accept: 'application/json' }
  if (body !== undefined) headers['Content-Type'] = 'application/json'
  if (idempotencyKey) headers['Idempotency-Key'] = idempotencyKey
  const token = tokenStore.get()
  if (token) headers.Authorization = `Bearer ${token}`

  let response: Response
  try {
    response = await fetch(path, {
      method,
      headers,
      body: body === undefined ? undefined : JSON.stringify(body),
      signal,
    })
  } catch (cause) {
    if (cause instanceof DOMException && cause.name === 'AbortError') throw cause // cancelled on purpose
    // No HTTP answer at all. For a money POST the outcome is UNKNOWN: the server may have processed it.
    // That's why the caller keeps the same Idempotency-Key for the retry.
    throw new ApiError(0, 'NETWORK_ERROR', 'Kosh could not be reached. Check your connection and try again.')
  }

  const data = await readJson(response)
  if (response.ok) return data as T

  const errorBody = isErrorBody(data) ? data : null
  if (response.status === 401 && token) {
    // Our token was rejected (expired after 1 h, or invalid): sign out everywhere. A 401 WITHOUT a token is just a
    // failed login, which the login form shows itself.
    tokenStore.clear()
  }
  throw new ApiError(
    response.status,
    errorBody?.code ?? `HTTP_${response.status}`,
    errorBody?.message ?? 'Something went wrong. Please try again.',
    errorBody,
  )
}

async function readJson(response: Response): Promise<unknown> {
  const type = response.headers.get('Content-Type') ?? ''
  if (!type.includes('application/json')) return null
  try {
    return await response.json()
  } catch {
    return null
  }
}

function isErrorBody(value: unknown): value is ApiErrorBody {
  return typeof value === 'object' && value !== null && 'code' in value && 'message' in value
}
