import { useQueryClient } from '@tanstack/react-query'
import { useCallback, useRef, useState } from 'react'
import { ApiError } from '../api/errors'
import { newIdempotencyKey } from '../api/idempotency'

/**
 * One money action the user means to do once ("send ₹300 to Ravi"), however many times the request is retried.
 *
 *  - submit(body) starts an intent: a new Idempotency-Key, remembered together with the exact body.
 *  - retry() resends THAT body with THAT key. After "outcome unknown" (no HTTP answer, or a 5xx) this is the only safe
 *    move: if the first attempt went through, the server replays its result instead of moving money twice (D7).
 *  - A final answer (success, or a 4xx, which stores nothing, D8) ends the intent; the next submit gets a new key.
 *  - A ref, not only the disabled button, blocks a second request: a fast double click can fire twice before React
 *    has re-rendered the button as disabled.
 */
export function useMoneyIntent<B, T>(run: (body: B, idempotencyKey: string) => Promise<T>) {
  const queryClient = useQueryClient()
  const intent = useRef<{ body: B; key: string } | null>(null)
  const inFlight = useRef(false)
  const [submitting, setSubmitting] = useState(false)
  const [result, setResult] = useState<T | null>(null)
  const [error, setError] = useState<unknown>(null)
  const [unknownOutcome, setUnknownOutcome] = useState(false)

  const send = useCallback(async () => {
    const current = intent.current
    if (!current || inFlight.current) return
    inFlight.current = true
    setSubmitting(true)
    setError(null)
    try {
      const value = await run(current.body, current.key)
      intent.current = null
      setUnknownOutcome(false)
      setResult(value)
      // Balance, chart and history changed: refetch them rather than patching cached numbers by hand.
      await queryClient.invalidateQueries()
    } catch (e) {
      const unknown = !(e instanceof ApiError) || e.status === 0 || e.status >= 500
      if (!unknown) intent.current = null
      setUnknownOutcome(unknown)
      setError(e)
      // Frozen while signed in: refresh /api/me so the frozen notice appears without a reload.
      if (e instanceof ApiError && e.code === 'ACCOUNT_FROZEN') void queryClient.invalidateQueries()
    } finally {
      inFlight.current = false
      setSubmitting(false)
    }
  }, [run, queryClient])

  /** A new intent: new key, this exact body. Ignored while an intent with an unknown outcome is open. */
  const submit = useCallback(
    (body: B) => {
      if (inFlight.current || intent.current) return
      intent.current = { body, key: newIdempotencyKey() }
      void send()
    },
    [send],
  )

  /** The same intent again: same body, same key. */
  const retry = useCallback(() => void send(), [send])

  /** Start over after a final answer. */
  const reset = useCallback(() => {
    if (unknownOutcome) return // never drop a key whose outcome we don't know yet
    intent.current = null
    setResult(null)
    setError(null)
  }, [unknownOutcome])

  return { submit, retry, reset, submitting, result, error, unknownOutcome }
}
