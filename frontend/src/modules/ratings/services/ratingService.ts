/** The ratings call: one live Customer Portal round trip each time, never cached (PP-RATING-U01). */
import { endpoints, requestPolicies } from '@/config/endpoints'
import type { FeedbackStatistic, RatingScope, RatingStatistics, RatingSubcategory } from '@/shared/contract'
import { ApiErrorCode, http, isApiError } from '@/shared/http'

import { RatingsUnavailable } from '../errors'
import type { FeedbackOption, RatingsResult, StarGroup, TopicRating } from '../types'

const ALL_SCOPES: RatingScope[] = ['OVERALL', 'SERVICE', 'FRIENDLINESS', 'ROOM']

const groups: Record<NonNullable<FeedbackStatistic['starGroup']>, StarGroup> = { STARS_1_2: 'low', STAR_3: 'middle', STARS_4_5: 'high' }

/** Which stars offer the option. Customer Portal's contract has no starGroup, but its codes say it: SERVICE_HIGH_1. */
function toGroup({ starGroup, optionCode }: FeedbackStatistic): StarGroup {
  if (starGroup) return groups[starGroup]
  if (optionCode.includes('_HIGH_')) return 'high'
  return optionCode.includes('_MID_') ? 'middle' : 'low'
}

const toFeedback = (dto: FeedbackStatistic): FeedbackOption => ({ code: dto.optionCode, label: dto.label, count: dto.count, percent: dto.percent, group: toGroup(dto) })

const toTopic = (dto: RatingSubcategory | null | undefined): TopicRating | null =>
  dto ? { average: dto.average, count: dto.count, feedback: dto.feedback.map(toFeedback) } : null

function toResult(dto: RatingStatistics, receivedAt: Date): RatingsResult {
  return {
    summary: {
      overall: dto.overall ? { average: dto.overall.average, count: dto.overall.count } : null,
      totalReviews: dto.totalReviews,
      topics: { service: toTopic(dto.subcategories?.service), friendliness: toTopic(dto.subcategories?.friendliness), room: toTopic(dto.subcategories?.room) },
    },
    reviews: (dto.comments ?? []).map((comment) => ({ id: comment.reviewId, stars: comment.overallStars, text: comment.comment, createdAt: comment.createdAt })),
    nextCursor: dto.commentsCursor,
    receivedAt: receivedAt.toISOString(),
  }
}

function isUnavailable(error: unknown): boolean {
  if (!isApiError(error)) return false
  return error.code === ApiErrorCode.RATINGS_UNAVAILABLE || error.code === ApiErrorCode.TIMEOUT || error.status === 503 || error.status === 504
}

export const ratingService = {
  /**
   * Statistics and a page of comments. The backend resends to Customer Portal after 1, 3 and 9 s
   * inside this one call, so the browser waits up to 20 s and never resends by itself.
   */
  async getRatings(options: { scopes?: RatingScope[]; commentsCursor?: string; signal?: AbortSignal } = {}): Promise<RatingsResult> {
    const query: Record<string, string> = { scope: (options.scopes ?? ALL_SCOPES).join(',') }
    if (options.commentsCursor) query.commentsCursor = options.commentsCursor
    try {
      const dto = await http.get<RatingStatistics>(endpoints.ratings, { query, signal: options.signal, ...requestPolicies.ratings })
      return toResult(dto, new Date())
    } catch (error) {
      throw isUnavailable(error) ? new RatingsUnavailable({ cause: error }) : error
    }
  },
}
