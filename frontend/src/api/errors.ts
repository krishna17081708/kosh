import type { ApiErrorBody } from './types'

/**
 * One error type for everything the API layer can throw, so screens branch on `code` (stable, from the backend)
 * and never on message text. status 0 = the request never got an HTTP answer (offline, server down, CORS).
 */
export class ApiError extends Error {
  readonly status: number
  readonly code: string
  readonly body: ApiErrorBody | null

  constructor(status: number, code: string, message: string, body: ApiErrorBody | null = null) {
    super(message)
    this.name = 'ApiError'
    this.status = status
    this.code = code
    this.body = body
  }

  /** 4xx: the request itself was wrong or refused. Retrying the same request can't help. */
  get isClientError(): boolean {
    return this.status >= 400 && this.status < 500
  }
}
