/** Ratings as Customer Portal reports them; shown as sent, never recomputed (PP-RATING-M01). */

export type RatingTopic = 'service' | 'friendliness' | 'room'

/** Which reviews picked a preset option: 1–2 stars, 3 stars, or 4–5 stars. */
export type StarGroup = 'low' | 'middle' | 'high'

export interface RatingScore {
  /** 1–5, or null before anyone has rated. */
  average: number | null
  count: number
}

export interface FeedbackOption {
  code: string
  label: string
  count: number
  /** As Customer Portal computed it. */
  percent: number
  group: StarGroup
}

export interface TopicRating extends RatingScore {
  feedback: FeedbackOption[]
}

export interface Review {
  id: string
  stars: number
  text: string
  createdAt: string
}

export interface RatingSummary {
  overall: RatingScore | null
  totalReviews: number
  topics: Record<RatingTopic, TopicRating | null>
}

export interface RatingsResult {
  summary: RatingSummary
  reviews: Review[]
  nextCursor: string | null
  /** When this answer arrived: the contract has no "last updated", so the screen shows this. */
  receivedAt: string
}
