import { useCallback, useEffect, useRef, useState } from 'react'

import { isCancelled, toUserError, type UserError, type UserErrorContext } from '@/shared/errors'

import { subscribeQuery, type QueryKey } from './queryRegistry'

export type QueryStatus = 'loading' | 'success' | 'error'

export interface UseApiQueryOptions<T> extends UserErrorContext {
  /** False waits (e.g. until a branch is chosen). */
  enabled?: boolean
  initialData?: T
  /** Keep showing the previous key's data while the new key loads (filters, not detail pages). */
  keepPreviousData?: boolean
}

export interface UseApiQueryResult<T> {
  data: T | undefined
  status: QueryStatus
  error: UserError | null
  /** True during any load, including a refresh with old data still shown. */
  fetching: boolean
  refetch: () => void
  /** Update the shown data after a change, without a round trip. */
  setData: (update: (current: T | undefined) => T | undefined) => void
}

/**
 * Reads server data for a page. A new key cancels the old request; a failed refresh keeps the
 * old data on screen (lists show a stale-data notice). Each request has a token (key + refetch
 * count), and the loading and error states are derived from which token last settled.
 */
export function useApiQuery<T>(key: QueryKey, fetcher: (signal: AbortSignal) => Promise<T>, options: UseApiQueryOptions<T> = {}): UseApiQueryResult<T> {
  const { enabled = true, initialData, subject, keepPreviousData = false } = options
  const keyHash = JSON.stringify(key)
  const [version, setVersion] = useState(0)
  const token = `${version}:${keyHash}`
  // Data is stored with the key it belongs to, so another room's details never flash on screen.
  const [entry, setEntry] = useState<{ key: string; data: T | undefined }>({ key: keyHash, data: initialData })
  const [settled, setSettled] = useState<{ token: string; error: UserError | null }>({ token: '', error: null })
  const fetcherRef = useRef(fetcher)
  useEffect(() => {
    fetcherRef.current = fetcher
  })

  useEffect(() => {
    if (!enabled) return
    const controller = new AbortController()
    fetcherRef.current(controller.signal).then(
      (result) => {
        if (controller.signal.aborted) return
        setEntry({ key: keyHash, data: result })
        setSettled({ token, error: null })
      },
      (failure: unknown) => {
        if (controller.signal.aborted || isCancelled(failure)) return
        setSettled({ token, error: toUserError(failure, { subject }) })
      },
    )
    return () => controller.abort()
  }, [token, keyHash, enabled, subject])

  const refetch = useCallback(() => setVersion((count) => count + 1), [])
  useEffect(() => subscribeQuery(JSON.parse(keyHash) as QueryKey, refetch), [keyHash, refetch])

  const setData = useCallback(
    (update: (current: T | undefined) => T | undefined) => setEntry((current) => ({ key: current.key, data: update(current.data) })),
    [],
  )

  const fetching = enabled && settled.token !== token
  const error = settled.token === token ? settled.error : null
  const ownData = entry.key === keyHash
  const data = ownData || keepPreviousData ? entry.data : undefined
  let status: QueryStatus = 'loading'
  if (error) status = 'error'
  else if (data !== undefined && (ownData || keepPreviousData)) status = 'success'
  return { data, status, error, fetching, refetch, setData }
}
