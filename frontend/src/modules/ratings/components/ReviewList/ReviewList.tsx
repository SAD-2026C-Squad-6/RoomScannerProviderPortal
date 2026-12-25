import { HeadlessList } from '@/headless'
import { StarIcon } from '@/ui'
import { formatDate } from '@/utils/dates'

import type { Review } from '../../types'

export interface ReviewListProps {
  reviews: readonly Review[]
  hasMore: boolean
  loadingMore: boolean
  loadMoreFailed: boolean
  onLoadMore: () => void
}

function Stars({ stars }: { stars: number }) {
  return (
    <span role="img" aria-label={`${stars} out of 5 stars`} className="inline-flex gap-0.5">
      {Array.from({ length: 5 }, (_, index) => (
        <StarIcon key={index} size={15} className={index < stars ? 'text-ink' : 'text-line'} aria-hidden="true" />
      ))}
    </span>
  )
}

/** Guests' comments with their overall stars, newest first, as Customer Portal sends them. */
export function ReviewList({ reviews, hasMore, loadingMore, loadMoreFailed, onLoadMore }: ReviewListProps) {
  return (
    <HeadlessList
      items={reviews}
      getKey={(review) => review.id}
      status="success"
      label="Comments"
      className="m-0 flex list-none flex-col p-0"
      itemClassName="border-b border-dashed border-line py-4 first:pt-0 last:border-b-0"
      renderItem={(review) => (
        <article className="flex flex-col gap-2">
          <div className="flex flex-wrap items-center justify-between gap-2">
            <Stars stars={review.stars} />
            <span className="text-meta text-ink-3">{formatDate(review.createdAt)}</span>
          </div>
          <p className="m-0 text-[15px] leading-relaxed">{review.text}</p>
        </article>
      )}
      empty={<p className="m-0 text-sm text-ink-3">No comments yet. They show here when guests leave one.</p>}
      pagination={{
        hasMore,
        loadingMore,
        onLoadMore,
        error: loadMoreFailed ? 'Ratings are unavailable right now. Try again.' : undefined,
        label: 'Show more comments',
        endText: reviews.length > 0 ? 'That’s every comment.' : undefined,
      }}
    />
  )
}
