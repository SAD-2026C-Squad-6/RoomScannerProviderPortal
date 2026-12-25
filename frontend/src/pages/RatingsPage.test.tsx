import { render, screen, within } from '@testing-library/react'
import userEvent from '@testing-library/user-event'
import { beforeEach, describe, expect, it, vi } from 'vitest'

import { httpError } from '@/test/fixtures'
import { ratingsService, type RatingStatistics } from '@/modules/ratings/services/ratingsService'
import RatingsPage from '@/pages/RatingsPage'

vi.mock('@/modules/ratings/services/ratingsService', async (importOriginal) => ({
  ...(await importOriginal<typeof import('@/modules/ratings/services/ratingsService')>()),
  ratingsService: { getRatings: vi.fn() },
}))

const getRatings = vi.mocked(ratingsService.getRatings)
const comment = (reviewId: string, overallStars: number, text: string) => ({ reviewId, overallStars, comment: text, createdAt: '2026-12-08T12:00:00Z' })
const stats = {
  providerId: 'p1',
  overall: { average: 4.6, count: 128 },
  subcategories: {
    service: { average: 4.7, count: 120, feedback: [{ optionCode: 'PROMPT', label: 'Prompt service', count: 60, percent: 50, starGroup: 'STARS_4_5' }] },
    friendliness: { average: 4.8, count: 121, feedback: [] },
    room: { average: 4.3, count: 118, feedback: [{ optionCode: 'CLEAN', label: 'Clean room', count: 90, percent: 76.3, starGroup: 'STARS_4_5' }] },
  },
  totalReviews: 128,
  comments: [comment('c1', 5, 'The lake at sunrise was worth the trip.')],
  commentsCursor: 'next-1',
} as RatingStatistics

beforeEach(() => {
  vi.resetAllMocks()
  getRatings.mockResolvedValue(stats)
})

describe('RatingsPage', () => {
  it('shows the overall score, the topics and the newest reviews', async () => {
    render(<RatingsPage />)
    expect(await screen.findByText('4.6')).toBeInTheDocument()
    expect(screen.getByText('out of 5 from 128 reviews')).toBeInTheDocument()
    const topics = screen.getByRole('tablist', { name: 'Scores by topic' })
    expect(within(topics).getAllByRole('tab').map((t) => t.textContent)).toEqual(['Service4.7', 'Friendliness4.8', 'Room4.3'])
    const reviews = screen.getByRole('region', { name: 'Reviews' })
    expect(within(reviews).getByRole('img', { name: '5 out of 5 stars' })).toBeInTheDocument()
    expect(within(reviews).getByText('8 Dec 2026')).toBeInTheDocument()
  })

  it('shows what guests said about the picked topic', async () => {
    render(<RatingsPage />)
    expect(await screen.findByText('Prompt service')).toBeInTheDocument()
    await userEvent.click(screen.getByRole('tab', { name: /^Room/ }))
    expect(screen.getByRole('tabpanel')).toHaveTextContent('Clean room76%')
  })

  it('loads more reviews until there are no more', async () => {
    render(<RatingsPage />)
    getRatings.mockResolvedValueOnce({ ...stats, comments: [comment('c2', 3, 'Check-in took forty minutes.')], commentsCursor: null })
    await userEvent.click(await screen.findByRole('button', { name: 'Show more reviews' }))
    expect(await screen.findByText('Check-in took forty minutes.')).toBeInTheDocument()
    expect(screen.queryByRole('button', { name: 'Show more reviews' })).not.toBeInTheDocument()
  })

  it('says why when the customer site does not answer, and Try again reloads', async () => {
    getRatings.mockRejectedValueOnce(httpError(503, { code: 'RATINGS_UNAVAILABLE', message: 'raw', details: [] }))
    render(<RatingsPage />)
    expect(await screen.findByRole('alert')).toHaveTextContent('Ratings can’t load right now. The customer site didn’t answer. Try again in a minute.')
    await userEvent.click(screen.getByRole('button', { name: 'Try again' }))
    expect(await screen.findByText('4.6')).toBeInTheDocument()
  })
})
