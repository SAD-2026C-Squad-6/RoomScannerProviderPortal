import { endpoints, requestPolicies } from '@/config/endpoints'
import type { components, operations } from '@/shared/api/catalogue-search'
import { http } from '@/shared/http'

// Hooks may not import @/shared/http, so they get ApiError from their service.
export { ApiError } from '@/shared/http'

export type RatingStatistics = components['schemas']['RatingStatistics']
export type RatingsQuery = NonNullable<operations['getProviderRatings']['parameters']['query']>
export type RatingScope = NonNullable<RatingsQuery['scope']>[number]

export const ratingsService = {
  getRatings: (query: RatingsQuery = {}) =>
    http.get<RatingStatistics>(endpoints.ratings, {
      query: { scope: query.scope?.length ? query.scope.join(',') : undefined, commentsCursor: query.commentsCursor },
      ...requestPolicies.ratings,
    }),
}
