import type { SessionBridgeEvent } from '@/state'

import { ApiError, ApiErrorCode, apiErrorFromResponse, isApiError } from './ApiError'
import { isSafeToRetry, isTransient, parseRetryAfter, retryDelayMs } from './retryPolicy'
import type { HttpMethod, HttpResponse, RefreshResponse, RequestOptions } from './types'
import { buildUrl } from './url'

/** What the client needs from the session. sessionBridge implements it; tests pass a fake. */
export interface SessionPort {
  getAccessToken(): string | null
  isAccessTokenExpiring(): boolean
  setAccessToken(value: string, expiresInSeconds: number): void
  notify(event: SessionBridgeEvent): void
}

export interface HttpClientConfig {
  /** Gateway origin; request paths are full contract paths starting with /api/v1. */
  origin: string
  session: SessionPort
  /** Path of the refresh endpoint (the refresh token travels as an HttpOnly cookie). */
  refreshPath: string
  /** How long a refreshed access token lasts; the refresh reply doesn't say. */
  accessTokenSeconds: number
  /** Paths whose 401 means "wrong credentials", not "token expired": never refresh for them. */
  noRefreshPaths?: readonly string[]
  /** Paths that need cookies sent cross-origin (the refresh cookie). Prefix match. */
  credentialedPathPrefix?: string
  timeoutMs?: number
  retries?: number
  fetch?: typeof fetch
  sleep?: (ms: number, signal?: AbortSignal) => Promise<void>
  random?: () => number
}

type NoBody = Omit<RequestOptions, 'body'>

const DEFAULT_TIMEOUT_MS = 15_000
const DEFAULT_RETRIES = 2
/** Refresh answers that mean the refresh cookie is missing, invalid or revoked. */
const REFRESH_REJECTED_STATUSES: ReadonlySet<number> = new Set([400, 401, 403])

function defaultSleep(ms: number, signal?: AbortSignal): Promise<void> {
  return new Promise((resolve, reject) => {
    if (signal?.aborted) return reject(signal.reason)
    const timer = setTimeout(resolve, ms)
    signal?.addEventListener(
      'abort',
      () => {
        clearTimeout(timer)
        reject(signal.reason)
      },
      { once: true },
    )
  })
}

function isRawBody(body: unknown): body is BodyInit {
  return typeof body === 'string' || body instanceof FormData || body instanceof Blob || body instanceof URLSearchParams
}

/** Links the caller's signal with a per-attempt timeout. */
function withTimeout(callerSignal: AbortSignal | undefined, timeoutMs: number) {
  const controller = new AbortController()
  let timedOut = false
  const timer = setTimeout(() => {
    timedOut = true
    controller.abort()
  }, timeoutMs)
  const onCallerAbort = () => controller.abort()
  callerSignal?.addEventListener('abort', onCallerAbort, { once: true })

  return {
    signal: controller.signal,
    didTimeout: () => timedOut,
    cleanup: () => {
      clearTimeout(timer)
      callerSignal?.removeEventListener('abort', onCallerAbort)
    },
  }
}

async function readBody(response: Response): Promise<unknown> {
  if (response.status === 204 || response.status === 205) return undefined
  const text = await response.text()
  if (text === '') return undefined
  const contentType = response.headers.get('content-type') ?? ''
  return contentType.includes('json') ? JSON.parse(text) : text
}

const abortedError = (cause?: unknown) =>
  new ApiError({ kind: 'aborted', code: ApiErrorCode.ABORTED, message: 'Request cancelled.', cause })

const sessionExpiredError = (cause: unknown) =>
  new ApiError({
    kind: 'http',
    status: 401,
    code: ApiErrorCode.SESSION_EXPIRED,
    message: 'Your session has expired. Please sign in again.',
    cause,
  })

/**
 * Shared REST HTTP helper class (FE-S03). Every service uses the configured instance `http`.
 * Per request it:
 * - joins the gateway origin and the contract path, serialises the query, sends JSON or multipart;
 * - adds the Bearer JWE (the only header the contract declares besides content negotiation);
 * - applies a per-attempt timeout and honours the caller's AbortSignal;
 * - refreshes the token once on 401 (one refresh shared by all concurrent calls), then resends;
 * - resends transient failures (network, timeout, 502/503/504, short 429) only for GET or
 *   requests marked `idempotent`, with backoff, Retry-After or a fixed schedule;
 * - turns every failure into an ApiError built from the contract's error envelope.
 */
export class HttpClient {
  readonly #origin: string
  readonly #session: SessionPort
  readonly #refreshPath: string
  readonly #accessTokenSeconds: number
  readonly #noRefreshPaths: ReadonlySet<string>
  readonly #credentialedPathPrefix?: string
  readonly #timeoutMs: number
  readonly #retries: number
  readonly #fetch: typeof fetch
  readonly #sleep: (ms: number, signal?: AbortSignal) => Promise<void>
  readonly #random: () => number
  #refreshInFlight: Promise<RefreshResponse> | null = null
  #outcomeInFlight: Promise<'refreshed' | 'rejected'> | null = null

  constructor(config: HttpClientConfig) {
    this.#origin = config.origin
    this.#session = config.session
    this.#refreshPath = config.refreshPath
    this.#accessTokenSeconds = config.accessTokenSeconds
    this.#noRefreshPaths = new Set([...(config.noRefreshPaths ?? []), config.refreshPath])
    this.#credentialedPathPrefix = config.credentialedPathPrefix
    this.#timeoutMs = config.timeoutMs ?? DEFAULT_TIMEOUT_MS
    this.#retries = config.retries ?? DEFAULT_RETRIES
    this.#fetch = config.fetch ?? ((input, init) => globalThis.fetch(input, init))
    this.#sleep = config.sleep ?? defaultSleep
    this.#random = config.random ?? Math.random
  }

  get<T>(path: string, options?: NoBody): Promise<T> {
    return this.request<T>('GET', path, options).then((r) => r.data)
  }

  post<T>(path: string, body?: unknown, options?: NoBody): Promise<T> {
    return this.request<T>('POST', path, { ...options, body }).then((r) => r.data)
  }

  put<T>(path: string, body?: unknown, options?: NoBody): Promise<T> {
    return this.request<T>('PUT', path, { ...options, body }).then((r) => r.data)
  }

  patch<T>(path: string, body?: unknown, options?: NoBody): Promise<T> {
    return this.request<T>('PATCH', path, { ...options, body }).then((r) => r.data)
  }

  delete<T = void>(path: string, options?: NoBody): Promise<T> {
    return this.request<T>('DELETE', path, options).then((r) => r.data)
  }

  /** Full response (status, headers). Needed when the status matters, e.g. archive 200 vs 202. */
  async request<T>(method: HttpMethod, path: string, options: RequestOptions = {}): Promise<HttpResponse<T>> {
    const usesAuth = options.auth ?? true
    const canRefresh = usesAuth && !this.#noRefreshPaths.has(path)
    const maxRetries = options.retries ?? this.#retries
    const retrySafe = isSafeToRetry(method, options.idempotent)

    let retriesUsed = 0
    let refreshed = false

    // Refresh ahead of time rather than sending a token we know is about to be rejected.
    if (canRefresh && this.#session.getAccessToken() !== null && this.#session.isAccessTokenExpiring()) {
      // Rejected: the session is over (already reported). Don't send the request without a token.
      if ((await this.#refreshOrExpire()) === 'rejected') throw sessionExpiredError(undefined)
      refreshed = true
    }

    for (;;) {
      const sentToken = usesAuth ? this.#session.getAccessToken() : null
      try {
        return await this.#attempt<T>(method, path, options, sentToken)
      } catch (caught) {
        const error = caught as ApiError

        if (error.status === 401 && canRefresh) {
          const current = this.#session.getAccessToken()
          // We sent a token and it is gone now: another request's refresh was rejected and the
          // session already ended (and was reported). Don't start a second refresh.
          if (sentToken !== null && current === null) throw sessionExpiredError(error)
          // Another request refreshed while this one was in flight: just resend.
          if (current !== null && current !== sentToken && !refreshed) {
            refreshed = true
            continue
          }
          if (!refreshed) {
            refreshed = true
            if ((await this.#refreshOrExpire()) === 'refreshed') continue
            throw sessionExpiredError(error)
          }
          // A fresh token was rejected too (revoked elsewhere): the session is over.
          this.#session.notify({ type: 'expired' })
          throw sessionExpiredError(error)
        }

        if (retriesUsed < maxRetries && retrySafe && isTransient(error)) {
          const delay = retryDelayMs(retriesUsed, error, { schedule: options.retryDelaysMs, random: this.#random })
          retriesUsed += 1
          try {
            await this.#sleep(delay, options.signal)
          } catch (reason) {
            throw abortedError(reason)
          }
          continue
        }

        throw error
      }
    }
  }

  /**
   * Rotates the refresh cookie and stores the new access token. Concurrent callers share one
   * request: refresh tokens are single-use, so two parallel refreshes would look like token
   * reuse and revoke the whole session. The auth service also uses this to restore a session
   * at start-up (StrictMode runs that effect twice).
   */
  refreshAccessToken(): Promise<RefreshResponse> {
    this.#refreshInFlight ??= (async () => {
      const { data } = await this.request<RefreshResponse>('POST', this.#refreshPath, { auth: false, retries: 0 })
      if (typeof data?.accessToken !== 'string') {
        throw new ApiError({
          kind: 'invalid-response',
          status: 200,
          code: ApiErrorCode.INVALID_RESPONSE,
          message: 'The refresh response had no access token.',
          body: data,
        })
      }
      this.#session.setAccessToken(data.accessToken, this.#accessTokenSeconds)
      this.#session.notify({ type: 'tokenRefreshed' })
      return data
    })().finally(() => {
      this.#refreshInFlight = null
    })
    return this.#refreshInFlight
  }

  /**
   * 'refreshed', or 'rejected' after telling the session it expired. Shared by concurrent
   * callers so 'expired' is reported once. Only 400/401/403 mean the refresh cookie is bad;
   * anything else (408, 429 rate limit, 5xx, network) is transient: it throws and the session
   * is kept.
   */
  #refreshOrExpire(): Promise<'refreshed' | 'rejected'> {
    this.#outcomeInFlight ??= (async (): Promise<'refreshed' | 'rejected'> => {
      try {
        await this.refreshAccessToken()
        return 'refreshed'
      } catch (error) {
        if (isApiError(error) && error.kind === 'http' && REFRESH_REJECTED_STATUSES.has(error.status)) {
          this.#session.notify({ type: 'expired' })
          return 'rejected'
        }
        throw error
      }
    })().finally(() => {
      this.#outcomeInFlight = null
    })
    return this.#outcomeInFlight
  }

  async #attempt<T>(method: HttpMethod, path: string, options: RequestOptions, accessToken: string | null): Promise<HttpResponse<T>> {
    if (options.signal?.aborted) throw abortedError(options.signal.reason)

    const headers = new Headers(options.headers)
    headers.set('Accept', 'application/json')
    if (accessToken) headers.set('Authorization', `Bearer ${accessToken}`)

    let body: BodyInit | undefined
    if (options.body !== undefined) {
      if (isRawBody(options.body)) {
        body = options.body // the browser sets the multipart boundary itself
      } else {
        body = JSON.stringify(options.body)
        headers.set('Content-Type', 'application/json')
      }
    }

    const credentialed = this.#credentialedPathPrefix !== undefined && path.startsWith(this.#credentialedPathPrefix)
    const timeout = withTimeout(options.signal, options.timeoutMs ?? this.#timeoutMs)
    try {
      const response = await this.#fetch(buildUrl(this.#origin, path, options.query), {
        method,
        headers,
        body,
        signal: timeout.signal,
        credentials: credentialed ? 'include' : 'same-origin',
      })

      let data: unknown
      try {
        data = await readBody(response)
      } catch (cause) {
        // Only an unparseable body is "invalid". An abort, timeout or dropped connection while
        // the body streams in goes to the outer catch, which classifies it like a failed fetch.
        if (!(cause instanceof SyntaxError) || timeout.signal.aborted) throw cause
        if (response.ok) {
          throw new ApiError({
            kind: 'invalid-response',
            status: response.status,
            code: ApiErrorCode.INVALID_RESPONSE,
            message: 'The server sent a response we could not read.',
            cause,
          })
        }
        data = undefined
      }

      if (!response.ok) {
        throw apiErrorFromResponse(
          response.status,
          data,
          parseRetryAfter(response.headers.get('retry-after')),
          response.headers.get('x-correlation-id') ?? response.headers.get('x-request-id') ?? undefined,
        )
      }

      return { data: data as T, status: response.status, headers: response.headers }
    } catch (error) {
      if (isApiError(error)) throw error
      if (options.signal?.aborted) throw abortedError(error)
      if (timeout.didTimeout()) {
        throw new ApiError({
          kind: 'timeout',
          code: ApiErrorCode.TIMEOUT,
          message: 'The server took too long to respond. Try again.',
          cause: error,
        })
      }
      throw new ApiError({
        kind: 'network',
        code: ApiErrorCode.NETWORK_ERROR,
        message: 'Could not reach the server. Check your connection and try again.',
        cause: error,
      })
    } finally {
      timeout.cleanup()
    }
  }
}
