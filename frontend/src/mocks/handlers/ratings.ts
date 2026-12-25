import { http, HttpResponse } from 'msw'

import { endpoints } from '@/config/endpoints'
import type { RatingStatistics } from '@/shared/contract'

import { ratingComments, ratingStatistics } from '../data/seed'
import { apiError, latency, paginate, requireAuth, serviceDown } from '../respond'

const SCOPES = ['OVERALL', 'SERVICE', 'FRIENDLINESS', 'ROOM']

/**
 * Statistics come from the Customer Portal on every call and are shown as sent, never recomputed.
 * Scopes not asked for come back null; comments are paged 20 at a time.
 */
export const ratingsHandlers = [
  http.get(endpoints.ratings, async ({ request }) => {
    await latency()
    const blocked = requireAuth(request) ?? serviceDown('ratings')
    if (blocked) return blocked
    const url = new URL(request.url)
    const scopes = (url.searchParams.get('scope') ?? SCOPES.join(',')).split(',').filter(Boolean)
    if (scopes.length === 0 || !scopes.every((scope) => SCOPES.includes(scope)))
      return apiError(400, 'INVALID_REQUEST', 'Unknown rating scope.', [{ field: 'scope', issue: `Use ${SCOPES.join(', ')}.` }])
    const comments = paginate(ratingComments, url, 'commentsCursor', 20)
    if (!comments) return apiError(400, 'INVALID_REQUEST', 'The comments cursor is not valid.', [{ field: 'commentsCursor', issue: 'Not valid.' }])
    const subcategories = ratingStatistics.subcategories!
    const body: RatingStatistics = {
      providerId: ratingStatistics.providerId,
      totalReviews: ratingStatistics.totalReviews,
      overall: scopes.includes('OVERALL') ? ratingStatistics.overall : null,
      subcategories: {
        service: scopes.includes('SERVICE') ? subcategories.service : null,
        friendliness: scopes.includes('FRIENDLINESS') ? subcategories.friendliness : null,
        room: scopes.includes('ROOM') ? subcategories.room : null,
      },
      comments: comments.items,
      commentsCursor: comments.nextCursor,
    }
    return HttpResponse.json(body)
  }),
]
