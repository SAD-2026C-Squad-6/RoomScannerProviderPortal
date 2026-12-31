import { endpoints } from '@/config/endpoints'
import { authorizeMockApi, http, HttpResponse, mockServer, setupMockApi } from '@/test/mockApi'

import { RatingsUnavailable } from '../errors'
import { ratingService } from './ratingService'

setupMockApi()
beforeEach(authorizeMockApi)

describe('ratingService', () => {
  it('reads every scope and maps the figures exactly as sent (PP-RATING-M01)', async () => {
    const result = await ratingService.getRatings()
    expect(result.summary.overall).toEqual({ average: 4.6, count: 128 })
    expect(result.summary.topics.service?.feedback[0]).toEqual({ code: 'FAST_CHECK_IN', label: 'Fast check-in', count: 64, percent: 52.9, group: 'high' })
    expect(result.summary.topics.friendliness?.feedback[1]).toMatchObject({ percent: 18.6, group: 'middle' })
    expect(result.reviews).toHaveLength(20)
    expect(result.reviews[0]).toMatchObject({ id: 'rv-1', stars: 4 })
    expect(result.nextCursor).not.toBeNull()
    expect(Number.isNaN(Date.parse(result.receivedAt))).toBe(false)
  })

  it('reads the star group from the option’s code when Customer Portal leaves starGroup out (PP-RATING-M01)', async () => {
    const option = (optionCode: string) => ({ optionCode, label: optionCode, count: 1, percent: 50, starGroup: null })
    const service = { average: 4, count: 2, feedback: ['SERVICE_LOW_1', 'SERVICE_MID_2', 'SERVICE_HIGH_1'].map(option) }
    const reply = { providerId: 'p1', overall: { average: 4, count: 2 }, subcategories: { service, friendliness: null, room: null }, totalReviews: 2, comments: [], commentsCursor: null }
    mockServer.use(http.get(endpoints.ratings, () => HttpResponse.json(reply)))
    const { summary } = await ratingService.getRatings()
    expect(summary.topics.service?.feedback.map((item) => item.group)).toEqual(['low', 'middle', 'high'])
  })

  it('asks only for the scopes needed, with the comments cursor', async () => {
    const urls: URL[] = []
    mockServer.events.on('request:start', ({ request }) => void urls.push(new URL(request.url)))
    const first = await ratingService.getRatings()
    const next = await ratingService.getRatings({ scopes: ['OVERALL'], commentsCursor: first.nextCursor! })
    mockServer.events.removeAllListeners()
    expect(urls[0]!.searchParams.get('scope')).toBe('OVERALL,SERVICE,FRIENDLINESS,ROOM')
    expect(Object.fromEntries(urls[1]!.searchParams)).toEqual({ scope: 'OVERALL', commentsCursor: first.nextCursor })
    expect(next.summary.topics.service).toBeNull()
    expect(next.reviews[0]!.id).toBe('rv-21')
  })

  it('reports Customer Portal not answering as RatingsUnavailable, without resending (PP-RATING-U02)', async () => {
    let calls = 0
    mockServer.use(
      http.get(endpoints.ratings, () => {
        calls += 1
        return HttpResponse.json({ code: 'RATINGS_UNAVAILABLE', message: 'Ratings are unavailable right now.' }, { status: 503 })
      }),
    )
    await expect(ratingService.getRatings()).rejects.toBeInstanceOf(RatingsUnavailable)
    expect(calls).toBe(1)
  })
})
