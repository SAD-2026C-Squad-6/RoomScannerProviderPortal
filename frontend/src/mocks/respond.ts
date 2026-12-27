/** Shared pieces for mock handlers: the contract's error envelope, auth, paging and failure switches. */
import { delay, HttpResponse } from 'msw'

import type { ApiErrorBody } from '@/shared/contract'

export const MOCK_TOKEN_PREFIX = 'mock.'

export function apiError(status: number, code: string, message: string, details?: ApiErrorBody['details'], headers?: Record<string, string>) {
  return HttpResponse.json<ApiErrorBody>({ code, message, ...(details?.length ? { details } : {}) }, { status, headers })
}

/** The Account Service's error shape: Problem Details with messages per field and no top-level code. */
export function accountError(status: number, detail: string, errors?: Record<string, { code: string; message: string }>, headers?: Record<string, string>) {
  return HttpResponse.json({ status, detail, ...(errors ? { errors } : {}) }, { status, headers })
}

export const notFound = () => apiError(404, 'NOT_FOUND', 'We could not find that.')

/** A mock access token: "mock.<expiry ms>". Expired tokens get 401 so the client refreshes. */
export function issueToken(expiresInSeconds: number): string {
  return `${MOCK_TOKEN_PREFIX}${Date.now() + expiresInSeconds * 1000}`
}

/** Returns a 401 response when the request has no valid mock token. */
export function requireAuth(request: Request) {
  const header = request.headers.get('authorization') ?? ''
  const token = header.replace(/^Bearer\s+/i, '')
  const expiry = Number(token.slice(MOCK_TOKEN_PREFIX.length))
  if (!token.startsWith(MOCK_TOKEN_PREFIX) || !Number.isFinite(expiry) || expiry < Date.now()) {
    return apiError(401, 'UNAUTHORIZED', 'Sign in again.')
  }
  return null
}

const FAIL_KEY = 'rs-mock-fail'

/**
 * Simulate an outage from the browser console: localStorage.setItem('rs-mock-fail', 'ratings,search')
 * Services: auth, account, catalogue, search, ratings, booking, discounts.
 */
export function failing(service: string): boolean {
  try {
    return (globalThis.localStorage?.getItem(FAIL_KEY) ?? '').split(',').map((entry) => entry.trim()).includes(service)
  } catch {
    return false
  }
}

export function serviceDown(service: string) {
  if (!failing(service)) return null
  if (service === 'ratings') return apiError(503, 'RATINGS_UNAVAILABLE', 'Ratings are unavailable right now.')
  if (service === 'auth') return apiError(503, 'AUTH_UNAVAILABLE', 'Sign-in is unavailable right now.')
  return apiError(503, 'SERVICE_UNAVAILABLE', 'The service is temporarily unavailable.', undefined, { 'Retry-After': '30' })
}

/** Realistic latency in the browser; none under Node (tests). */
export const latency = () => delay()

/** Opaque-looking cursor over an offset. */
export function paginate<T>(items: readonly T[], url: URL, cursorParam = 'cursor', defaultLimit = 20) {
  const limit = Number(url.searchParams.get('limit') ?? defaultLimit)
  const raw = url.searchParams.get(cursorParam)
  const offset = raw ? Number(atob(raw)) : 0
  if (!Number.isInteger(limit) || limit < 1 || limit > 50 || !Number.isInteger(offset) || offset < 0) return null
  const slice = items.slice(offset, offset + limit)
  const next = offset + limit < items.length ? btoa(String(offset + limit)) : null
  return { items: slice, nextCursor: next }
}

export const invalidPaging = () => apiError(400, 'INVALID_REQUEST', 'The cursor or limit is not valid.', [{ field: 'limit', issue: 'Use 1 to 50.' }])

export async function readJson<T>(request: Request): Promise<Partial<T> | null> {
  try {
    return (await request.json()) as Partial<T>
  } catch {
    return null
  }
}

export const nowIso = () => new Date().toISOString()

/** How long Booking takes to accept a new room or close an archived one. Tests shorten it. */
export const mockTiming = { settleMs: 2500 }

/** An MSW route for an endpoint builder: route(endpoints.booking.approve, 'bookingRef') → '…/:bookingRef/approve'. */
export function route(build: (value: string) => string, param: string): string {
  return build('__param__').replace('__param__', `:${param}`)
}
