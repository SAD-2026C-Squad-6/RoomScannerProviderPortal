import { act, renderHook, waitFor } from '@testing-library/react'
import { beforeEach, describe, expect, it, vi } from 'vitest'

import { httpError } from '@/test/fixtures'

import { ratingsService, type RatingStatistics } from '../services/ratingsService'
import { useRatings } from './useRatings'

vi.mock('../services/ratingsService', async (importOriginal) => ({
  ...(await importOriginal<typeof import('../services/ratingsService')>()),
  ratingsService: { getRatings: vi.fn() },
}))

const getRatings = vi.mocked(ratingsService.getRatings)
const apiError = (status: number, code: string) => httpError(status, { code, message: 'raw', details: [] })
const comment = (reviewId: string, overallStars: number) => ({ reviewId, overallStars, comment: `Review ${reviewId}`, createdAt: '2026-12-08T00:00:00Z' })

const firstPage = {
  providerId: 'p1',
  overall: { average: 4.6, count: 128 },
  subcategories: {
    service: { average: 4.7, count: 120, feedback: [{ optionCode: 'PROMPT_SERVICE', label: 'Prompt service', count: 60, percent: 50, starGroup: 'STARS_4_5' }] },
    friendliness: null,
    room: { average: 4.3, count: 118, feedback: [] },
  },
  totalReviews: 128,
  comments: [comment('c1', 5), comment('c2', 3)],
  commentsCursor: 'next-1',
} as RatingStatistics

beforeEach(() => {
  vi.resetAllMocks()
  getRatings.mockResolvedValue(firstPage)
})

async function loaded() {
  const hook = renderHook(() => useRatings())
  await waitFor(() => expect(hook.result.current.loading).toBe(false))
  return hook.result
}

describe('useRatings', () => {
  it('reads the overall score, the topics guests scored, and the first comments', async () => {
    const result = await loaded()
    expect(result.current).toMatchObject({ average: 4.6, totalReviews: 128, hasMore: true, error: null })
    expect(result.current.topics.map((t) => [t.key, t.average])).toEqual([
      ['SERVICE', 4.7],
      ['ROOM', 4.3],
    ])
    expect(result.current.comments.map((c) => c.reviewId)).toEqual(['c1', 'c2'])
  })

  it('appends the next page of comments with the cursor, and stops at the last page', async () => {
    const result = await loaded()
    getRatings.mockResolvedValueOnce({ ...firstPage, comments: [comment('c3', 4)], commentsCursor: null })

    await act(() => result.current.loadMore())

    expect(getRatings).toHaveBeenLastCalledWith({ scope: ['OVERALL'], commentsCursor: 'next-1' })
    expect(result.current.comments.map((c) => c.reviewId)).toEqual(['c1', 'c2', 'c3'])
    expect(result.current.hasMore).toBe(false)
  })

  it('keeps the shown comments when the next page fails', async () => {
    const result = await loaded()
    getRatings.mockRejectedValueOnce(apiError(503, 'RATINGS_UNAVAILABLE'))

    await act(() => result.current.loadMore())

    expect(result.current.comments).toHaveLength(2)
    expect(result.current.moreError).toMatch(/^Ratings can’t load right now/)
    expect(result.current.hasMore).toBe(true)
  })

  it('shows the design copy when the customer site does not answer, and recovers on reload', async () => {
    getRatings.mockRejectedValueOnce(apiError(503, 'RATINGS_UNAVAILABLE'))
    const result = await loaded()
    expect(result.current.error).toBe('Ratings can’t load right now. The customer site didn’t answer. Try again in a minute.')

    act(() => result.current.reload())
    await waitFor(() => expect(result.current.loading).toBe(false))
    expect(result.current.error).toBeNull()
    expect(result.current.average).toBe(4.6)
  })

  it('has no average when there are no reviews yet', async () => {
    getRatings.mockResolvedValue({ ...firstPage, overall: { average: null, count: 0 }, totalReviews: 0, comments: [], commentsCursor: null })
    const result = await loaded()
    expect(result.current).toMatchObject({ average: null, totalReviews: 0, comments: [], hasMore: false })
  })
})
