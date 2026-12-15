import { afterEach, describe, expect, it, vi } from 'vitest'

import { ratingsService } from './ratingsService'

function mockFetch() {
  const fn = vi.fn().mockImplementation(async () => new Response('{}', { status: 200 }))
  vi.stubGlobal('fetch', fn)
  return fn
}

const sentQuery = (fetchMock: ReturnType<typeof mockFetch>) => new URL(fetchMock.mock.calls[0]![0] as string, 'http://localhost').searchParams

afterEach(() => vi.unstubAllGlobals())

describe('ratingsService.getRatings', () => {
  it('sends scope comma-separated in one key (form, explode: false)', async () => {
    const fetchMock = mockFetch()
    await ratingsService.getRatings({ scope: ['OVERALL', 'ROOM'], commentsCursor: 'c2' })

    const query = sentQuery(fetchMock)
    expect(query.getAll('scope')).toEqual(['OVERALL,ROOM'])
    expect(query.get('commentsCursor')).toBe('c2')
  })

  it('leaves scope out when the list is empty or missing, so the server returns all scopes', async () => {
    const fetchMock = mockFetch()
    await ratingsService.getRatings({ scope: [] })
    await ratingsService.getRatings()

    for (const call of fetchMock.mock.calls) {
      expect(new URL(call[0] as string, 'http://localhost').searchParams.has('scope')).toBe(false)
    }
  })
})
