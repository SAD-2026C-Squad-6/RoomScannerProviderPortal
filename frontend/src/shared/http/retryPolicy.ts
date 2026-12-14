import { ApiErrorCode, type ApiError } from './ApiError'
import type { HttpMethod } from './types'

/** Longest Retry-After we wait for automatically; anything longer goes back to the UI. */
export const MAX_AUTO_RETRY_AFTER_SECONDS = 10

/**
 * A request may be resent only when doing it twice cannot cause a second effect. GET always
 * qualifies; anything else only when the caller marks it `idempotent` from the contract.
 * POST creates and version-checked PATCH/PUT must not be resent blindly: a lost response
 * would turn into a duplicate or a spurious VERSION_CONFLICT.
 */
export function isSafeToRetry(method: HttpMethod, idempotent = false): boolean {
  return method === 'GET' || idempotent
}

/** Transient failures worth another try. Caller aborts and 4xx answers are final. */
export function isTransient(error: ApiError): boolean {
  if (error.kind === 'network' || error.kind === 'timeout') return true
  if (error.kind !== 'http') return false

  // A long Retry-After (any status) goes straight back to the UI instead of hanging the call:
  // the per-attempt timeout does not cover the wait between attempts.
  if (error.retryAfterSeconds !== undefined && error.retryAfterSeconds > MAX_AUTO_RETRY_AFTER_SECONDS) return false

  if (error.status === 503) {
    // The login breaker is open: fail fast and show "unavailable" (PP-LOGIN-U06).
    return error.code !== ApiErrorCode.AUTH_UNAVAILABLE
  }
  if (error.status === 429) {
    // Without Retry-After we don't know how long the limit lasts: let the UI decide.
    return error.retryAfterSeconds !== undefined
  }
  return error.status === 502 || error.status === 504
}

/**
 * Delay before retry number `attempt` (0-based). Retry-After wins when the server sent one;
 * then the endpoint's fixed schedule (e.g. ratings 1 s / 3 s / 9 s); otherwise exponential
 * backoff with full jitter (≤ 300 ms, ≤ 900 ms, ...), capped at 3 s.
 */
export function retryDelayMs(
  attempt: number,
  error: ApiError,
  options: { schedule?: readonly number[]; random?: () => number } = {},
): number {
  if (error.retryAfterSeconds !== undefined) return error.retryAfterSeconds * 1000
  const fixed = options.schedule?.[Math.min(attempt, options.schedule.length - 1)]
  if (fixed !== undefined) return fixed
  const ceiling = Math.min(3000, 300 * 3 ** attempt)
  return Math.round((options.random ?? Math.random)() * ceiling)
}

/** Retry-After as seconds. Accepts delta-seconds or an HTTP date. */
export function parseRetryAfter(header: string | null, now = Date.now()): number | undefined {
  if (!header) return undefined
  const seconds = Number(header)
  if (Number.isFinite(seconds)) return Math.max(0, seconds)
  const date = Date.parse(header)
  return Number.isNaN(date) ? undefined : Math.max(0, Math.ceil((date - now) / 1000))
}
