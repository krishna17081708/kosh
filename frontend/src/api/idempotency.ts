/**
 * Idempotency-Key rules on the client (PLAN §11, D7):
 *  - one NEW key per user intent (the moment the user fills in the form and presses Send);
 *  - the SAME key for every retry of that intent, including after a network error, where the outcome is unknown:
 *    if the first attempt went through, the server replays its result instead of moving money twice;
 *  - throw the key away once the intent has a final answer (success, blocked, a business error) or the form changes.
 * crypto.randomUUID needs a secure context: https, or localhost in development.
 */
export function newIdempotencyKey(): string {
  return crypto.randomUUID()
}
