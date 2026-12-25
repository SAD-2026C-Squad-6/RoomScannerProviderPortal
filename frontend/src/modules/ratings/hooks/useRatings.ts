import { useEffect, useState } from 'react'

import { ApiError, ratingsService, type RatingStatistics } from '../services/ratingsService'

export type RatingComment = NonNullable<RatingStatistics['comments']>[number]
type Subcategory = NonNullable<NonNullable<RatingStatistics['subcategories']>['service']>
export type FeedbackStatistic = Subcategory['feedback'][number]

export type TopicKey = 'SERVICE' | 'FRIENDLINESS' | 'ROOM'
export interface RatingTopic {
  key: TopicKey
  average: number | null
  count: number
  feedback: FeedbackStatistic[]
}

/** Copy from the design's Errors screen, by the contract's error code. */
export function describeRatingsError(error: unknown): string {
  const code = error instanceof ApiError ? error.code : undefined
  if (code === 'RATINGS_UNAVAILABLE') return 'Ratings can’t load right now. The customer site didn’t answer. Try again in a minute.'
  if (code === 'UNAUTHORIZED') return 'You’ve been signed out. Sign in again to carry on.'
  return 'Something went wrong on our side. Try again.'
}

export interface RatingsState {
  average: number | null
  totalReviews: number
  topics: RatingTopic[]
  comments: RatingComment[]
  loading: boolean
  error: string | null
  reload: () => void
  hasMore: boolean
  loadingMore: boolean
  moreError: string | null
  loadMore: () => Promise<void>
}

type Result = { key: string; data: RatingStatistics; error?: never } | { key: string; data?: never; error: string }
type More = { key: string; comments: RatingComment[]; cursor: string | null }

const topicOrder: [TopicKey, 'service' | 'friendliness' | 'room'][] = [
  ['SERVICE', 'service'],
  ['FRIENDLINESS', 'friendliness'],
  ['ROOM', 'room'],
]

export function useRatings(): RatingsState {
  const [attempt, setAttempt] = useState(0)
  const [result, setResult] = useState<Result>()
  const [more, setMore] = useState<More>()
  const [loadingMore, setLoadingMore] = useState(false)
  const [moreError, setMoreError] = useState<string | null>(null)

  const key = String(attempt)
  useEffect(() => {
    let live = true // drops an answer that arrives after a newer request (contract: no stale replies)
    ratingsService.getRatings().then(
      (data) => live && setResult({ key, data }),
      (e: unknown) => live && setResult({ key, error: describeRatingsError(e) }),
    )
    return () => {
      live = false
    }
  }, [key])

  const done = result?.key === key
  const stats = done ? (result.data ?? null) : null
  const extra = more?.key === key ? more : null
  const cursor = extra ? extra.cursor : (stats?.commentsCursor ?? null)

  const loadMore = async () => {
    if (!cursor || loadingMore) return
    setLoadingMore(true)
    setMoreError(null)
    try {
      const page = await ratingsService.getRatings({ scope: ['OVERALL'], commentsCursor: cursor })
      setMore({ key, comments: [...(extra?.comments ?? []), ...(page.comments ?? [])], cursor: page.commentsCursor })
    } catch (e) {
      setMoreError(describeRatingsError(e))
    } finally {
      setLoadingMore(false)
    }
  }

  const subcategories = stats?.subcategories
  return {
    average: stats?.overall?.average ?? null,
    totalReviews: stats?.totalReviews ?? 0,
    topics: subcategories
      ? topicOrder.flatMap(([topicKey, field]) => {
          const s = subcategories[field]
          return s ? [{ key: topicKey, average: s.average, count: s.count, feedback: s.feedback }] : []
        })
      : [],
    comments: [...(stats?.comments ?? []), ...(extra?.comments ?? [])],
    loading: !done,
    error: done ? (result.error ?? null) : null,
    reload: () => {
      setMoreError(null)
      setAttempt((n) => n + 1)
    },
    hasMore: !!cursor,
    loadingMore,
    moreError,
    loadMore,
  }
}
