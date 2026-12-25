import { useCallback, useEffect, useRef, useState } from 'react'

import { isCancelled, toUserError, type UserError, type UserErrorContext } from '@/shared/errors'

import { subscribeQuery, type QueryKey } from './queryRegistry'
import type { QueryStatus } from './useApiQuery'

export interface CursorPageResult<T> {
  items: T[]
  nextCursor: string | null
}

export interface UseCursorListResult<T> {
  items: T[]
  status: QueryStatus
  error: UserError | null
  hasMore: boolean
  loadingMore: boolean
  loadMoreError: UserError | null
  loadMore: () => void
  refetch: () => void
  /** Change loaded rows after an action (approve, archive) without reloading every page. */
  setItems: (update: (items: T[]) => T[]) => void
}

interface Pages<T> {
  key: string | null
  items: T[]
  nextCursor: string | null
}

/**
 * A cursor-paged list (every contract list: pass nextCursor back until null). Feeds HeadlessList:
 * the first page, then more pages on scroll or "Load more"; a new key starts again from page one.
 */
export function useCursorList<T>(
  key: QueryKey,
  fetchPage: (cursor: string | undefined, signal: AbortSignal) => Promise<CursorPageResult<T>>,
  options: UserErrorContext & { enabled?: boolean } = {},
): UseCursorListResult<T> {
  const { enabled = true, subject } = options
  const keyHash = JSON.stringify(key)
  const [version, setVersion] = useState(0)
  const token = `${version}:${keyHash}`
  // Rows are stored with their key: another branch's rooms never show under this branch.
  const [pages, setPages] = useState<Pages<T>>({ key: null, items: [], nextCursor: null })
  const [settled, setSettled] = useState<{ token: string; error: UserError | null }>({ token: '', error: null })
  const [more, setMore] = useState<{ token: string; loading: boolean; error: UserError | null }>({ token: '', loading: false, error: null })
  const fetchRef = useRef(fetchPage)
  useEffect(() => {
    fetchRef.current = fetchPage
  })
  const moreController = useRef<AbortController | null>(null)

  useEffect(() => {
    if (!enabled) return
    const controller = new AbortController()
    moreController.current?.abort()
    fetchRef.current(undefined, controller.signal).then(
      (page) => {
        if (controller.signal.aborted) return
        setPages({ key: keyHash, items: page.items, nextCursor: page.nextCursor })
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
  useEffect(() => () => moreController.current?.abort(), [])

  const own = pages.key === keyHash
  const loadingMore = more.token === token && more.loading
  const cursor = own ? pages.nextCursor : null

  const loadMore = useCallback(() => {
    if (!cursor || loadingMore) return
    const controller = new AbortController()
    moreController.current = controller
    setMore({ token, loading: true, error: null })
    fetchRef.current(cursor, controller.signal).then(
      (page) => {
        if (controller.signal.aborted) return
        setPages((current) => ({ key: current.key, items: [...current.items, ...page.items], nextCursor: page.nextCursor }))
        setMore({ token, loading: false, error: null })
      },
      (failure: unknown) => {
        if (controller.signal.aborted || isCancelled(failure)) return
        setMore({ token, loading: false, error: toUserError(failure, { subject }) })
      },
    )
  }, [cursor, loadingMore, subject, token])

  const error = settled.token === token ? settled.error : null
  let status: QueryStatus = 'loading'
  if (error) status = 'error'
  else if (own) status = 'success'

  return {
    items: own ? pages.items : [],
    status,
    error,
    hasMore: cursor !== null,
    loadingMore,
    loadMoreError: more.token === token ? more.error : null,
    loadMore,
    refetch,
    setItems: useCallback((update: (items: T[]) => T[]) => setPages((current) => ({ ...current, items: update(current.items) })), []),
  }
}
