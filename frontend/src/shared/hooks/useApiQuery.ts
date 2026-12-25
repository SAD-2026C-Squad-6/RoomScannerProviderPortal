import { useCallback, useEffect, useRef, useState } from 'react'

export type QueryStatus = 'idle' | 'loading' | 'success' | 'error'

export interface ApiQuery<T> {
  status: QueryStatus
  data: T | undefined
  /** What the fetcher threw (an ApiError for service calls). */
  error: unknown
  /** True while a request is in flight, including a reload that keeps the previous data. */
  isFetching: boolean
  /** Runs the fetcher again for the same key. */
  reload: () => void
  /** Replaces the cached data locally, e.g. with a mutation's response. */
  setData: (update: T | ((current: T | undefined) => T)) => void
}

interface State<T> {
  key: string | null
  status: QueryStatus
  data: T | undefined
  error: unknown
  isFetching: boolean
}

/**
 * Loads server data for module hooks (FE-L03): one request per `key`, the previous request
 * aborted when the key changes or the component unmounts, late answers ignored. A `null` key
 * means "nothing to load yet". The fetcher may change identity between renders; only the key
 * triggers a request.
 */
export function useApiQuery<T>(key: string | null, fetcher: (signal: AbortSignal) => Promise<T>): ApiQuery<T> {
  const fetcherRef = useRef(fetcher)
  useEffect(() => {
    fetcherRef.current = fetcher
  })
  const [attempt, setAttempt] = useState(0)
  const [state, setState] = useState<State<T>>(() => ({
    key,
    status: key === null ? 'idle' : 'loading',
    data: undefined,
    error: null,
    isFetching: key !== null,
  }))

  // A new key starts from scratch: never show one room's data under another room's key.
  if (state.key !== key) {
    setState({ key, status: key === null ? 'idle' : 'loading', data: undefined, error: null, isFetching: key !== null })
  }

  useEffect(() => {
    if (key === null) return
    const controller = new AbortController()
    fetcherRef.current(controller.signal).then(
      (data) => {
        if (controller.signal.aborted) return
        setState({ key, status: 'success', data, error: null, isFetching: false })
      },
      (error: unknown) => {
        if (controller.signal.aborted) return
        setState((current) => ({
          key,
          status: 'error',
          data: current.key === key ? current.data : undefined,
          error,
          isFetching: false,
        }))
      },
    )
    return () => controller.abort()
  }, [key, attempt])

  const reload = useCallback(() => {
    // A retry after a failure shows as loading again rather than leaving the error up.
    setState((current) =>
      current.key === null ? current : { ...current, isFetching: true, status: current.status === 'error' ? 'loading' : current.status, error: null },
    )
    setAttempt((n) => n + 1)
  }, [])

  const setData = useCallback((update: T | ((current: T | undefined) => T)) => {
    setState((current) => {
      const data = typeof update === 'function' ? (update as (value: T | undefined) => T)(current.data) : update
      return { ...current, status: 'success', data, error: null }
    })
  }, [])

  const visible = state.key === key ? state : { status: key === null ? 'idle' : 'loading', data: undefined, error: null, isFetching: key !== null }

  return {
    status: visible.status as QueryStatus,
    data: visible.data as T | undefined,
    error: visible.error,
    isFetching: visible.isFetching,
    reload,
    setData,
  }
}
