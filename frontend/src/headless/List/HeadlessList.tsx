import type { ReactNode } from 'react'

import { Button, EmptyState, Notice, Skeleton, StatusLine } from '@/ui'
import { cx } from '@/utils/cx'

import { listStyles } from './List.styles'
import type { HeadlessListProps } from './types'
import { useHeadlessList } from './useHeadlessList'
import { useLoadMoreSentinel } from './useLoadMoreSentinel'

/**
 * Collection behaviour shared by every list (rooms, bookings, search results, comments): the
 * loading, error, empty and loaded states, paging, and per-entry templates and actions supplied by
 * the page. It knows nothing about what the entries are.
 */
export function HeadlessList<T>({
  items,
  getKey,
  status,
  renderItem,
  renderActions,
  label,
  as = 'ul',
  className,
  itemClassName,
  empty,
  error,
  onRetry,
  retryLabel = 'Try again',
  renderLoading,
  loadingCount = 3,
  refreshing = false,
  pagination,
}: HeadlessListProps<T>) {
  const { view, staleError } = useHeadlessList({ status, itemCount: items.length })
  const sentinelRef = useLoadMoreSentinel({
    enabled: Boolean(pagination?.auto && pagination.hasMore && !pagination.loadingMore && !pagination.error),
    onLoadMore: () => pagination?.onLoadMore(),
  })

  const retry = onRetry && (
    <Button variant="secondary" size="md" onClick={onRetry}>
      {retryLabel}
    </Button>
  )

  if (view === 'loading') {
    return (
      <div className={listStyles.loading} aria-busy="true" aria-label={label}>
        {renderLoading ? renderLoading() : Array.from({ length: loadingCount }, (_, index) => <Skeleton key={index} className={listStyles.skeletonRow} />)}
      </div>
    )
  }

  if (view === 'error') {
    return (
      <Notice tone="error" actions={retry}>
        {error ?? 'This list could not be loaded.'}
      </Notice>
    )
  }

  if (view === 'empty') return <>{empty ?? <EmptyState title="Nothing here yet." />}</>

  const ItemTag = as === 'div' ? 'div' : 'li'
  const ListTag = as
  const entries: ReactNode = items.map((item, index) => (
    <ItemTag key={getKey(item)} className={typeof itemClassName === 'function' ? itemClassName(item) : itemClassName}>
      {renderItem(item, { index, actions: renderActions?.(item) ?? null })}
    </ItemTag>
  ))

  return (
    <>
      {staleError && (
        <Notice tone="error" actions={retry}>
          {error ?? 'This list could not be refreshed.'}
        </Notice>
      )}
      <ListTag aria-label={label} aria-busy={refreshing || pagination?.loadingMore || undefined} className={cx(listStyles.list, className)}>
        {entries}
      </ListTag>
      {pagination && (
        <div className={listStyles.footer}>
          {pagination.hasMore && <span ref={sentinelRef} aria-hidden="true" />}
          {pagination.error && <StatusLine tone="error">{pagination.error}</StatusLine>}
          {pagination.hasMore ? (
            <Button variant="secondary" size="md" loading={pagination.loadingMore} loadingText="Loading…" onClick={pagination.onLoadMore}>
              {pagination.label ?? 'Load more'}
            </Button>
          ) : (
            pagination.endText && <p className={listStyles.end}>{pagination.endText}</p>
          )}
        </div>
      )}
    </>
  )
}
