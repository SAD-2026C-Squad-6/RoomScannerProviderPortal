import type { QueryParams, QueryPrimitive } from './types'

/**
 * Joins the gateway origin and a full contract path (starting with /api/v1) and appends the
 * query. null/undefined/'' values are skipped; arrays repeat the key.
 */
export function buildUrl(origin: string, path: string, query?: QueryParams): string {
  const params = new URLSearchParams()
  for (const [key, value] of Object.entries(query ?? {})) {
    if (value === null || value === undefined || value === '') continue
    const values: readonly QueryPrimitive[] = Array.isArray(value) ? value : [value as QueryPrimitive]
    values.forEach((item) => params.append(key, String(item)))
  }

  const search = params.toString()
  const suffix = path.startsWith('/') ? path : `/${path}`
  return `${origin.replace(/\/+$/, '')}${suffix}${search ? `?${search}` : ''}`
}
