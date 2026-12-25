import type { ReactNode } from 'react'

export type ListStatus = 'loading' | 'success' | 'error'

/** What the list hands to the page's row template for each entry. */
export interface ListItemContext {
  index: number
  /** The caller's actions for this entry (renderActions), for the template to place. */
  actions: ReactNode
}

export interface ListPagination {
  hasMore: boolean
  loadingMore: boolean
  onLoadMore: () => void
  /** Message when the last "load more" failed; the button stays for a retry. */
  error?: ReactNode
  /** Load the next page when the end of the list scrolls into view (lazy loading). */
  auto?: boolean
  label?: string
  /** Shown once every page is loaded, e.g. "That's every provider that matches." */
  endText?: ReactNode
}

export interface HeadlessListProps<T> {
  items: readonly T[]
  getKey: (item: T) => string
  status: ListStatus
  /** Row template: how one entry looks on this page. */
  renderItem: (item: T, context: ListItemContext) => ReactNode
  /** Per-entry actions supplied by the page (Approve, Archive…). */
  renderActions?: (item: T) => ReactNode
  /** Accessible name of the list. */
  label?: string
  as?: 'ul' | 'ol' | 'div'
  className?: string
  itemClassName?: string | ((item: T) => string)
  /** Shown when the list loaded and is empty. */
  empty?: ReactNode
  /** Message when loading failed. */
  error?: ReactNode
  onRetry?: () => void
  retryLabel?: string
  /** Custom first-load placeholder; skeleton rows by default. */
  renderLoading?: () => ReactNode
  loadingCount?: number
  /** True while reloading with the old items still shown. */
  refreshing?: boolean
  pagination?: ListPagination
}

export type ListView = 'loading' | 'error' | 'empty' | 'items'
