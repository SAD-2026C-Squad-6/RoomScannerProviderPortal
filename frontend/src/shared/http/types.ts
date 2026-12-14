export type HttpMethod = 'GET' | 'POST' | 'PUT' | 'PATCH' | 'DELETE'

export type QueryPrimitive = string | number | boolean
/**
 * Arrays repeat the key (amenities=A&amenities=B), the contract's form/explode style.
 * For comma-separated params (ratings `scope`) pass `values.join(',')`.
 */
export type QueryParams = Record<string, QueryPrimitive | readonly QueryPrimitive[] | null | undefined>

export interface RequestOptions {
  query?: QueryParams
  /** Plain objects/arrays are sent as JSON. FormData and Blob are sent as-is (multipart uploads). */
  body?: unknown
  headers?: Record<string, string>
  signal?: AbortSignal
  /** Per-attempt timeout. Default 15 s. */
  timeoutMs?: number
  /** Send the access JWE and refresh on 401. Default true; false for public endpoints. */
  auth?: boolean
  /**
   * Repeating this request cannot cause a second effect, so transient failures may be resent.
   * GET is always treated as idempotent. Opt in for others only where the contract says so
   * (e.g. room archive). Never for creates.
   */
  idempotent?: boolean
  /** Max automatic retries for transient failures. Default 2; 0 disables. */
  retries?: number
  /** Fixed delays between retries (e.g. ratings: [1000, 3000, 9000]). Default: jittered backoff. */
  retryDelaysMs?: readonly number[]
}

export interface HttpResponse<T> {
  data: T
  status: number
  headers: Headers
}

/** Every cursor-paged list in the contract: pass `nextCursor` back as `cursor` until null. */
export interface CursorPage<T> {
  items: T[]
  nextCursor: string | null
}

export interface CursorQuery {
  cursor?: string
  /** 1–50, default 20. */
  limit?: number
}

/** Refresh response. Extra fields (e.g. the user) pass through for the auth service. */
export interface RefreshResponse {
  accessToken: string
  expiresIn: number
  [key: string]: unknown
}
