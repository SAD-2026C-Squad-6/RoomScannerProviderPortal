import { useMemo, useState } from 'react'

export interface HeadlessListOptions<T> {
  items: readonly T[]
  pageSize?: number
  /** Keep a row when this returns true. The caller owns the filter values. */
  filter?: (item: T) => boolean
  /** Comparator, as for Array.prototype.sort. */
  sort?: (a: T, b: T) => number
}

export interface HeadlessListState<T> {
  /** Rows on the current page, after filter and sort. */
  rows: T[]
  /** Rows after filter, across all pages. */
  total: number
  /** 1-based. */
  page: number
  pageCount: number
  setPage: (page: number) => void
}

/** Filter, sort and page state for any list (client-side: over the items already loaded). */
export function useHeadlessList<T>({ items, pageSize = 20, filter, sort }: HeadlessListOptions<T>): HeadlessListState<T> {
  const [requested, setRequested] = useState(1)

  const prepared = useMemo(() => {
    const kept = filter ? items.filter(filter) : [...items]
    return sort ? kept.sort(sort) : kept
  }, [items, filter, sort])

  const pageCount = Math.max(1, Math.ceil(prepared.length / pageSize))
  // Clamp, so archiving the last row of the last page does not leave an empty page.
  const page = Math.min(Math.max(1, requested), pageCount)
  const rows = prepared.slice((page - 1) * pageSize, page * pageSize)

  return { rows, total: prepared.length, page, pageCount, setPage: setRequested }
}
