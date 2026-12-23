import { EmptyState } from '@/ui'

import { averageText, percentText, reviewsText, starGroupLabels, topicLabels } from '../../format'
import type { RatingTopic, StarGroup, TopicRating } from '../../types'

export interface TopicFeedbackProps {
  topic: RatingTopic
  rating: TopicRating | null
}

const order: StarGroup[] = ['high', 'middle', 'low']

/**
 * What guests picked for one topic, grouped by their stars, with Customer Portal's count and
 * percent shown as sent (PP-RATING-M01: Provider Portal doesn't compute them).
 */
export function TopicFeedback({ topic, rating }: TopicFeedbackProps) {
  if (!rating) return <EmptyState title={`No ${topicLabels[topic].toLowerCase()} ratings yet`} />
  return (
    <div className="flex flex-col gap-5">
      <p className="m-0 text-sm">
        <strong className="font-display text-2xl">{averageText(rating.average)}</strong>
        <span className="text-ink-3"> out of 5 from {reviewsText(rating.count)}</span>
      </p>
      {order.map((group) => {
        const options = rating.feedback.filter((option) => option.group === group)
        if (options.length === 0) return null
        return (
          <section key={group} aria-label={starGroupLabels[group]} className="flex flex-col gap-2">
            <h3 className="m-0 text-meta font-semibold text-ink-3">{starGroupLabels[group]}</h3>
            <ul className="m-0 flex list-none flex-col gap-2 p-0">
              {options.map((option) => (
                <li key={option.code} className="grid grid-cols-[minmax(0,1fr)_minmax(80px,1.2fr)_110px] items-center gap-3 text-sm">
                  <span>{option.label}</span>
                  <span className="h-2.5 overflow-hidden rounded-full bg-sunken" aria-hidden="true">
                    <span className="block h-full rounded-full bg-sage-600" style={{ width: `${Math.min(option.percent, 100)}%` }} />
                  </span>
                  <span className="text-right tabular-nums">
                    {option.count} · {percentText(option.percent)}
                  </span>
                </li>
              ))}
            </ul>
          </section>
        )
      })}
      <p className="m-0 text-meta text-ink-3">Percent is of the {topicLabels[topic].toLowerCase()} reviews that picked an option, as the customer site counts them.</p>
    </div>
  )
}
