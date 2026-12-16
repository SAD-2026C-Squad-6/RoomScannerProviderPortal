/**
 * The one error type services and hooks see. Hooks branch on `kind`, `status` and `code`,
 * never on raw fetch errors or response bodies.
 */

export type ApiErrorKind = 'http' | 'network' | 'timeout' | 'aborted' | 'invalid-response'

export const ApiErrorCode = {
  // Contract ApiError.code values (Catalogue and Search 1.0.0-draft).
  INVALID_REQUEST: 'INVALID_REQUEST',
  UNAUTHORIZED: 'UNAUTHORIZED',
  NOT_FOUND: 'NOT_FOUND',
  VERSION_CONFLICT: 'VERSION_CONFLICT',
  IMAGE_LIMIT_REACHED: 'IMAGE_LIMIT_REACHED',
  PAYLOAD_TOO_LARGE: 'PAYLOAD_TOO_LARGE',
  UNSUPPORTED_MEDIA_TYPE: 'UNSUPPORTED_MEDIA_TYPE',
  RATINGS_UNAVAILABLE: 'RATINGS_UNAVAILABLE',
  SERVICE_UNAVAILABLE: 'SERVICE_UNAVAILABLE',
  // Gateway (context §6: rate limit, login circuit breaker).
  RATE_LIMITED: 'RATE_LIMITED',
  /** Login circuit breaker open (PP-LOGIN-U06): not the same as wrong credentials. */
  AUTH_UNAVAILABLE: 'AUTH_UNAVAILABLE',
  // Fallbacks for statuses whose body is not the contract envelope.
  FORBIDDEN: 'FORBIDDEN',
  /** A bare 409: some conflict, but the server did not say it was a stale version. */
  CONFLICT: 'CONFLICT',
  // Client side: no usable response.
  SESSION_EXPIRED: 'SESSION_EXPIRED',
  NETWORK_ERROR: 'NETWORK_ERROR',
  TIMEOUT: 'TIMEOUT',
  ABORTED: 'ABORTED',
  INVALID_RESPONSE: 'INVALID_RESPONSE',
} as const

/** One entry of the contract's ApiError.details. */
export interface ApiErrorIssue {
  field: string
  issue: string
}

interface ApiErrorInit {
  kind: ApiErrorKind
  status?: number
  code: string
  message: string
  issues?: ApiErrorIssue[]
  retryAfterSeconds?: number
  body?: unknown
  cause?: unknown
}

export class ApiError extends Error {
  readonly kind: ApiErrorKind
  /** HTTP status, or 0 when no response arrived. */
  readonly status: number
  readonly code: string
  /** The contract's `details`, in order. */
  readonly issues: ApiErrorIssue[]
  /** `details` keyed by field, for form errors. `request` means the request as a whole. */
  readonly fieldErrors: Record<string, string>
  /** From Retry-After (gateway 429 / 503). */
  readonly retryAfterSeconds?: number
  /** The raw error body, for debugging. */
  readonly body?: unknown

  constructor(init: ApiErrorInit) {
    super(init.message, { cause: init.cause })
    this.name = 'ApiError'
    this.kind = init.kind
    this.status = init.status ?? 0
    this.code = init.code
    this.issues = init.issues ?? []
    this.fieldErrors = Object.fromEntries(this.issues.map(({ field, issue }) => [field, issue]))
    this.retryAfterSeconds = init.retryAfterSeconds
    this.body = init.body
  }

  get isValidation() {
    return this.status === 400 || this.status === 422
  }

  get isUnauthorized() {
    return this.status === 401
  }

  /** Absent, or owned by another provider (the contract answers 404 for both). */
  get isNotFound() {
    return this.status === 404
  }

  /** 409: stale `version` or a state conflict (e.g. image limit). Reload and let the user retry. */
  get isConflict() {
    return this.status === 409
  }

  get isVersionConflict() {
    return this.code === ApiErrorCode.VERSION_CONFLICT
  }

  get isRateLimited() {
    return this.status === 429
  }

  /** No usable answer from the backend right now: gateway/upstream down, network or timeout. */
  get isUnavailable() {
    return (
      this.status === 502 || this.status === 503 || this.status === 504 || this.kind === 'network' || this.kind === 'timeout'
    )
  }
}

export function isApiError(error: unknown): error is ApiError {
  return error instanceof ApiError
}

const fallbackByStatus: Record<number, { code: string; message: string }> = {
  400: { code: ApiErrorCode.INVALID_REQUEST, message: 'Some details are not valid.' },
  401: { code: ApiErrorCode.UNAUTHORIZED, message: 'Please sign in again.' },
  403: { code: ApiErrorCode.FORBIDDEN, message: 'You do not have permission to do that.' },
  404: { code: ApiErrorCode.NOT_FOUND, message: 'We could not find that.' },
  // Only the server's VERSION_CONFLICT code means a stale version; a bare 409 stays generic.
  409: { code: ApiErrorCode.CONFLICT, message: 'This changed while you were working. Reload and try again.' },
  413: { code: ApiErrorCode.PAYLOAD_TOO_LARGE, message: 'The file is too large.' },
  415: { code: ApiErrorCode.UNSUPPORTED_MEDIA_TYPE, message: 'That file type is not supported.' },
  422: { code: ApiErrorCode.INVALID_REQUEST, message: 'Some details are not valid.' },
  429: { code: ApiErrorCode.RATE_LIMITED, message: 'Too many requests. Wait a moment and try again.' },
  502: { code: ApiErrorCode.SERVICE_UNAVAILABLE, message: 'The service is temporarily unavailable. Try again shortly.' },
  503: { code: ApiErrorCode.SERVICE_UNAVAILABLE, message: 'The service is temporarily unavailable. Try again shortly.' },
  504: { code: ApiErrorCode.SERVICE_UNAVAILABLE, message: 'The service is temporarily unavailable. Try again shortly.' },
}

function asNonEmptyString(value: unknown): string | undefined {
  return typeof value === 'string' && value.trim() !== '' ? value : undefined
}

function readIssues(value: unknown): ApiErrorIssue[] {
  if (!Array.isArray(value)) return []
  return value.flatMap((item: unknown) => {
    const entry = item as { field?: unknown; issue?: unknown } | null
    const field = asNonEmptyString(entry?.field)
    const issue = asNonEmptyString(entry?.issue)
    return field && issue ? [{ field, issue }] : []
  })
}

/**
 * Builds an ApiError from a non-2xx response. Reads the contract envelope
 * `{code, message, details: [{field, issue}]}`. Anything else (a gateway HTML page, a
 * framework default error) falls back to a status-based code and readable message.
 */
export function apiErrorFromResponse(status: number, body: unknown, retryAfterSeconds?: number): ApiError {
  const envelope = typeof body === 'object' && body !== null ? (body as Record<string, unknown>) : null
  const fallback = fallbackByStatus[status] ?? {
    code: status >= 500 ? ApiErrorCode.SERVICE_UNAVAILABLE : `HTTP_${status}`,
    message: 'Something went wrong. Try again.',
  }

  return new ApiError({
    kind: 'http',
    status,
    code: asNonEmptyString(envelope?.code) ?? fallback.code,
    message: asNonEmptyString(envelope?.message) ?? fallback.message,
    issues: readIssues(envelope?.details),
    retryAfterSeconds,
    body,
  })
}
