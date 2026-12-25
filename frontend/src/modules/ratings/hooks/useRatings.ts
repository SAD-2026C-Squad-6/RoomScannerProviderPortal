import { useCallback, useState } from 'react'

import { useApiQuery } from '@/shared/hooks'

import { RatingsUnavailable } from '../errors'
import { ratingService } from '../services'
import type { Review } from '../types'

export const ratingsKeys = { all: ['ratings'] as const }

interface ExtraPages {
  /** The answer these pages continue (its receivedAt); a refresh starts over. */
  key: string
  reviews: Review[]
  cursor: string | null
}

/**
 * The provider's ratings, fetched live from Customer Portal (PP-RATING-S01, U01). Refresh asks
 * again; a failed refresh keeps the last figures on screen. More comments load on request.
 */
export function useRatings() {
  const query = useApiQuery(ratingsKeys.all, (signal) => ratingService.getRatings({ signal }), { subject: 'rating' })
  const base = query.data
  const [extra, setExtra] = useState<ExtraPages>({ key: '', reviews: [], cursor: null })
  const [more, setMore] = useState({ loading: false, failed: false })
  const own = base !== undefined && extra.key === base.receivedAt
  const cursor = own ? extra.cursor : (base?.nextCursor ?? null)

  const loadMore = useCallback(async () => {
    if (!base || !cursor || more.loading) return
    setMore({ loading: true, failed: false })
    try {
      // Only comments are needed: ask for the smallest scope.
      const page = await ratingService.getRatings({ scopes: ['OVERALL'], commentsCursor: cursor })
      setExtra((current) => ({ key: base.receivedAt, reviews: [...(current.key === base.receivedAt ? current.reviews : []), ...page.reviews], cursor: page.nextCursor }))
      setMore({ loading: false, failed: false })
    } catch {
      setMore({ loading: false, failed: true })
    }
  }, [base, cursor, more.loading])

  return {
    status: query.status,
    summary: base?.summary,
    reviews: base ? [...base.reviews, ...(own ? extra.reviews : [])] : [],
    receivedAt: base?.receivedAt,
    /** Asking Customer Portal again, with the last figures still shown. */
    refreshing: query.fetching && base !== undefined,
    error: query.error,
    /** Customer Portal didn't answer: show the contract's wording and a manual retry (PP-RATING-U02). */
    unavailable: query.error?.cause instanceof RatingsUnavailable,
    refresh: query.refetch,
    hasMore: cursor !== null,
    loadMore,
    loadingMore: more.loading,
    loadMoreFailed: more.failed,
  }
}

export type RatingsState = ReturnType<typeof useRatings>
