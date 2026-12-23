import { Button, cardStyles } from '@/ui'
import { cx } from '@/utils/cx'

import { averageText, reviewsText, topicLabels } from '../../format'
import type { RatingSummary, RatingTopic } from '../../types'

export interface RatingScoresProps {
  summary: RatingSummary
  receivedAt: string
  refreshing: boolean
  onRefresh: () => void
}

const topics: RatingTopic[] = ['friendliness', 'service', 'room']
const timeFormat = new Intl.DateTimeFormat('en-GB', { hour: '2-digit', minute: '2-digit' })

/** The overall score and each topic's average, as Customer Portal reports them (PP-RATING-S01). */
export function RatingScores({ summary, receivedAt, refreshing, onRefresh }: RatingScoresProps) {
  const { overall } = summary
  return (
    <aside aria-labelledby="rating-overall" className={cx(cardStyles.base, cardStyles.variants.raised, 'flex flex-col gap-6 p-6')}>
      <div id="rating-overall" className="flex flex-col gap-1">
        <span className="font-display text-[72px] leading-none font-extrabold tracking-[-0.045em]">{averageText(overall?.average ?? null)}</span>
        <span className="text-sm text-ink-3">
          out of 5 from {reviewsText(overall?.count ?? summary.totalReviews)}
        </span>
      </div>
      <section aria-labelledby="rating-topics" className="flex flex-col gap-3">
        <h2 id="rating-topics" className="m-0 font-display text-lg font-bold tracking-title">
          Scores by topic
        </h2>
        <ul className="m-0 flex list-none flex-col gap-2.5 p-0">
          {topics.map((topic) => {
            const score = summary.topics[topic]
            return (
              <li key={topic} className="grid grid-cols-[96px_minmax(0,1fr)_32px] items-center gap-3 text-sm">
                <span>{topicLabels[topic]}</span>
                <span className="h-2.5 overflow-hidden rounded-full bg-sunken" aria-hidden="true">
                  <span className="block h-full rounded-full bg-ink" style={{ width: `${((score?.average ?? 0) / 5) * 100}%` }} />
                </span>
                <span className="text-right font-semibold tabular-nums">{averageText(score?.average ?? null)}</span>
              </li>
            )
          })}
        </ul>
        <p className="m-0 text-meta text-ink-3">Guests score each topic out of 5 on the customer site. These are its figures, unchanged.</p>
      </section>
      <div className="flex flex-wrap items-center gap-3 border-t-2 border-dotted border-ink pt-4">
        <Button variant="secondary" size="md" loading={refreshing} loadingText="Asking the customer site…" onClick={onRefresh}>
          Refresh
        </Button>
        <span className="text-meta text-ink-3">Received at {timeFormat.format(new Date(receivedAt))}</span>
      </div>
    </aside>
  )
}
