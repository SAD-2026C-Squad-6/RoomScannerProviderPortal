import { useCallback, useEffect, useRef } from 'react'

interface Options {
  enabled: boolean
  onLoadMore: () => void
  /** How early to start loading before the end is visible. */
  rootMargin?: string
}

/**
 * Returns a ref for an element at the end of a list; when it scrolls into view, onLoadMore runs.
 * Without IntersectionObserver it does nothing, and the visible "Load more" button still works.
 */
export function useLoadMoreSentinel({ enabled, onLoadMore, rootMargin = '240px' }: Options) {
  const onLoadMoreRef = useRef(onLoadMore)
  useEffect(() => {
    onLoadMoreRef.current = onLoadMore
  })
  const observer = useRef<IntersectionObserver | null>(null)

  const ref = useCallback(
    (node: Element | null) => {
      observer.current?.disconnect()
      observer.current = null
      if (!node || !enabled || typeof IntersectionObserver === 'undefined') return
      observer.current = new IntersectionObserver(
        (entries) => {
          if (entries.some((entry) => entry.isIntersecting)) onLoadMoreRef.current()
        },
        { rootMargin },
      )
      observer.current.observe(node)
    },
    [enabled, rootMargin],
  )

  useEffect(() => () => observer.current?.disconnect(), [])
  return ref
}
