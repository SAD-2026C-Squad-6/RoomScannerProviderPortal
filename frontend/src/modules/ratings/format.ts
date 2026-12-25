import type { RatingTopic, StarGroup } from './types'

export const topicLabels: Record<RatingTopic, string> = { service: 'Service', friendliness: 'Friendliness', room: 'Room' }

export const starGroupLabels: Record<StarGroup, string> = {
  high: 'From 4 and 5 star reviews',
  middle: 'From 3 star reviews',
  low: 'From 1 and 2 star reviews',
}

/** "4.6"; a dash before anyone has rated. */
export const averageText = (average: number | null) => (average === null ? '–' : average.toFixed(1))

/** Percent exactly as Customer Portal sent it: "52.9%". */
export const percentText = (percent: number) => `${percent}%`

export const reviewsText = (count: number) => (count === 1 ? '1 review' : `${count.toLocaleString('en-US')} reviews`)
