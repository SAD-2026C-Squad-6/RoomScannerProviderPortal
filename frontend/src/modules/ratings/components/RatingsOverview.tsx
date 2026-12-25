import { ActionButton, EmptyState, Skeleton } from '@/shared/ui'

import { useRatings } from '../hooks/useRatings'
import { ReviewList } from './ReviewList'
import { TopicScores } from './TopicScores'

/** The Ratings screen: overall score, scores by topic and guest reviews. Owns the data through useRatings. */
export function RatingsOverview() {
  const ratings = useRatings()
  const { loading, error } = ratings

  return (
    <div className="flex flex-col gap-7">
      <h1 className="font-display text-display font-extrabold tracking-display">Ratings</h1>
      {error ? (
        <div className="card">
          <EmptyState role="alert" action={<ActionButton onClick={ratings.reload}>Try again</ActionButton>}>
            {error}
          </EmptyState>
        </div>
      ) : (
        <div className="flex flex-wrap items-start gap-7">
          <aside aria-busy={loading} className="flex min-w-0 flex-[1_1_340px] flex-col gap-5">
            {loading ? (
              <Skeleton className="h-24 w-2/3 rounded-field" />
            ) : (
              <p className="flex items-baseline gap-3">
                {ratings.average !== null && (
                  <span className="font-display text-score font-extrabold tracking-display">{ratings.average.toFixed(1)}</span>
                )}
                <span className="text-body text-ink-2">
                  {ratings.average !== null ? `out of 5 from ${ratings.totalReviews} reviews` : 'No ratings yet.'}
                </span>
              </p>
            )}
            <TopicScores topics={ratings.topics} />
          </aside>
          <ReviewList
            comments={ratings.comments}
            loading={loading}
            hasMore={ratings.hasMore}
            loadingMore={ratings.loadingMore}
            moreError={ratings.moreError}
            onMore={() => void ratings.loadMore()}
          />
        </div>
      )}
    </div>
  )
}
