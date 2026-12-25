import { HeadlessList } from '@/headless'
import { ActionButton, EmptyState, Skeleton } from '@/shared/ui'
import { formatDate } from '@/utils/format'

import type { RatingComment } from '../hooks/useRatings'

export interface ReviewListProps {
  comments: readonly RatingComment[]
  loading: boolean
  hasMore: boolean
  loadingMore: boolean
  /** Design copy when the next page failed; the reviews shown stay. */
  moreError: string | null
  onMore: () => void
}

/** Guest reviews, newest first, with a button for the next page. */
export function ReviewList({ comments, loading, hasMore, loadingMore, moreError, onMore }: ReviewListProps) {
  return (
    <section aria-label="Reviews" aria-busy={loading || loadingMore} className="flex min-w-0 flex-[999_1_560px] flex-col gap-3.5">
      <ul className="card overflow-hidden">
        <HeadlessList
          rows={comments}
          getKey={(c) => c.reviewId}
          loading={loading}
          renderLoading={() =>
            [0, 1, 2].map((i) => (
              <li key={i} aria-hidden="true" className="flex flex-col gap-2 border-b border-dashed border-line px-6 py-5">
                <Skeleton className="h-4 w-1/4 rounded-full" />
                <Skeleton className="h-4 w-3/4 rounded-full" />
              </li>
            ))
          }
          renderEmpty={() => <EmptyState as="li">No reviews yet.</EmptyState>}
          renderRow={(c) => (
            <li className="flex flex-col gap-2 border-b border-dashed border-line px-6 py-5 last:border-b-0">
              <div className="flex flex-wrap items-baseline justify-between gap-2">
                <span role="img" aria-label={`${c.overallStars} out of 5 stars`} className="text-lg tracking-[2px]">
                  <span className="text-ink">{'★'.repeat(c.overallStars)}</span>
                  <span className="text-line">{'★'.repeat(5 - c.overallStars)}</span>
                </span>
                <span className="text-meta text-ink-3">{formatDate(c.createdAt)}</span>
              </div>
              <p className="max-w-[65ch] text-base leading-normal">{c.comment}</p>
            </li>
          )}
        />
      </ul>
      {moreError && (
        <p role="alert" className="text-meta font-semibold text-danger">
          {moreError}
        </p>
      )}
      {hasMore && !loading && (
        <ActionButton className="self-start" disabled={loadingMore} aria-busy={loadingMore} onClick={onMore}>
          Show more reviews
        </ActionButton>
      )}
    </section>
  )
}
