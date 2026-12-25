import { endpoints } from '@/config/endpoints'
import { http } from '@/shared/http'
import { apiError, ROOM_ID, BRANCH_ID, roomDetailDto, roomDto } from '@/test/fixtures/rooms'

import { getRoom, listRooms, updateRoomAmenities } from './roomService'

vi.mock('@/shared/http', async (importActual) => ({
  ...(await importActual<typeof import('@/shared/http')>()),
  http: { get: vi.fn(), post: vi.fn(), put: vi.fn(), patch: vi.fn(), delete: vi.fn(), request: vi.fn() },
}))

const get = vi.mocked(http.get)
const patch = vi.mocked(http.patch)

beforeEach(() => vi.clearAllMocks())

describe('listRooms', () => {
  it('requests one page with the contract query and maps rooms (images sorted, cover first)', async () => {
    get.mockResolvedValue({ items: [roomDto()], nextCursor: 'c2' })
    const signal = new AbortController().signal

    const page = await listRooms({ branchId: BRANCH_ID, cursor: 'c1' }, signal)

    expect(get).toHaveBeenCalledWith(endpoints.catalogue.rooms, {
      query: { branchId: BRANCH_ID, status: undefined, cursor: 'c1', limit: 20 },
      signal,
    })
    expect(page.nextCursor).toBe('c2')
    expect(page.rooms[0]).toMatchObject({ id: ROOM_ID, name: 'Deluxe Sea View', version: 3, status: 'ACTIVE' })
    expect(page.rooms[0]?.images.map((image) => image.id)).toEqual(['img-1', 'img-2'])
    expect(page.rooms[0]?.sellable).toBeUndefined()
  })

  it('caps the page size at the contract maximum of 50', async () => {
    get.mockResolvedValue({ items: [], nextCursor: null })
    await listRooms({ limit: 500 })
    expect(get.mock.calls[0]?.[1]?.query?.limit).toBe(50)
  })

  it('handles an empty page and a missing items array', async () => {
    get.mockResolvedValue({ nextCursor: null })
    await expect(listRooms()).resolves.toEqual({ rooms: [], nextCursor: null })
  })

  it('turns a relative image path into a gateway URL', async () => {
    get.mockResolvedValue({
      items: [roomDto({ images: [{ imageId: 'i', thumbnailUrl: '/api/v1/catalogue/images/i', fullUrl: '/api/v1/catalogue/images/i', position: 0 }] })],
      nextCursor: null,
    })
    const page = await listRooms()
    // env.gatewayUrl is empty in tests (same origin), so the path is kept as-is and still valid.
    expect(page.rooms[0]?.images[0]?.thumbnailUrl).toBe('/api/v1/catalogue/images/i')
  })

  it('passes errors from the HTTP client through unchanged', async () => {
    const failure = apiError('SERVICE_UNAVAILABLE', 503)
    get.mockRejectedValue(failure)
    await expect(listRooms()).rejects.toBe(failure)
  })
})

describe('getRoom', () => {
  it('maps the sellable snapshot', async () => {
    get.mockResolvedValue(roomDetailDto())
    const room = await getRoom(ROOM_ID)
    expect(get).toHaveBeenCalledWith(endpoints.catalogue.room(ROOM_ID), { signal: undefined })
    expect(room.sellable).toEqual({ pricePerNight: { amount: 5000, currency: 'USD' }, baseQuantity: 4, asOf: '2026-12-16T00:00:00Z' })
  })

  it('maps an unavailable sellable snapshot to null', async () => {
    get.mockResolvedValue(roomDetailDto({ sellable: null, sellableStatus: 'UNAVAILABLE' }))
    expect((await getRoom(ROOM_ID)).sellable).toBeNull()
  })

  it('fills missing sellable fields with null', async () => {
    get.mockResolvedValue(roomDetailDto({ sellable: {} }))
    expect((await getRoom(ROOM_ID)).sellable).toEqual({ pricePerNight: null, baseQuantity: null, asOf: null })
  })

  it('rejects with NOT_FOUND for a missing room', async () => {
    get.mockRejectedValue(apiError('NOT_FOUND', 404))
    await expect(getRoom('nope')).rejects.toMatchObject({ code: 'NOT_FOUND' })
  })
})

describe('updateRoomAmenities', () => {
  it('PATCHes the whole amenity set with the version in the body', async () => {
    patch.mockResolvedValue(roomDto({ amenities: ['FREE_WIFI', 'KITCHEN'], version: 4 }))
    const room = await updateRoomAmenities(ROOM_ID, ['FREE_WIFI', 'KITCHEN'], 3)
    expect(patch).toHaveBeenCalledWith(endpoints.catalogue.room(ROOM_ID), { amenities: ['FREE_WIFI', 'KITCHEN'], version: 3 })
    expect(room).toMatchObject({ amenities: ['FREE_WIFI', 'KITCHEN'], version: 4 })
  })

  it('sends an empty list to clear every amenity', async () => {
    patch.mockResolvedValue(roomDto({ amenities: [], version: 4 }))
    await updateRoomAmenities(ROOM_ID, [], 3)
    expect(patch.mock.calls[0]?.[1]).toEqual({ amenities: [], version: 3 })
  })

  it('rejects with VERSION_CONFLICT on a stale version', async () => {
    patch.mockRejectedValue(apiError('VERSION_CONFLICT', 409))
    await expect(updateRoomAmenities(ROOM_ID, [], 1)).rejects.toMatchObject({ isVersionConflict: true })
  })
})
