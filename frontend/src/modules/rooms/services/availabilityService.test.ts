import { endpoints } from '@/config/endpoints'
import { http } from '@/shared/http'
import { apiError, ROOM_ID } from '@/test/fixtures/rooms'

import { getRoomAvailability } from './availabilityService'

vi.mock('@/shared/http', async (importActual) => ({
  ...(await importActual<typeof import('@/shared/http')>()),
  http: { get: vi.fn(), post: vi.fn(), put: vi.fn(), patch: vi.fn(), delete: vi.fn(), request: vi.fn() },
}))

const get = vi.mocked(http.get)

beforeEach(() => vi.clearAllMocks())

describe('getRoomAvailability', () => {
  it('requests [from, to) and indexes nights by date', async () => {
    get.mockResolvedValue({
      roomId: ROOM_ID,
      from: '2027-04-01',
      to: '2027-05-01',
      nights: [
        { date: '2027-04-01', available: 3, total: 4 },
        { date: '2027-04-02', available: 0, total: 4 },
      ],
    })
    const signal = new AbortController().signal

    const result = await getRoomAvailability(ROOM_ID, '2027-04-01', '2027-05-01', signal)

    expect(get).toHaveBeenCalledWith(endpoints.booking.roomAvailability(ROOM_ID), { query: { from: '2027-04-01', to: '2027-05-01' }, signal })
    expect(result.nights['2027-04-01']).toEqual({ available: 3, total: 4 })
    expect(result.nights['2027-04-02']).toEqual({ available: 0, total: 4 })
    expect(result.nights['2027-04-03']).toBeUndefined()
  })

  it('clamps negative counts (overbooking) to zero and defaults missing fields', async () => {
    get.mockResolvedValue({ roomId: ROOM_ID, nights: [{ date: '2027-04-01', available: -1, total: 2 }] })
    const result = await getRoomAvailability(ROOM_ID, '2027-04-01', '2027-05-01')
    expect(result).toEqual({ from: '2027-04-01', to: '2027-05-01', nights: { '2027-04-01': { available: 0, total: 2 } } })
  })

  it('rejects with NOT_FOUND while the Booking endpoint does not exist', async () => {
    get.mockRejectedValue(apiError('NOT_FOUND', 404))
    await expect(getRoomAvailability(ROOM_ID, '2027-04-01', '2027-05-01')).rejects.toMatchObject({ isNotFound: true })
  })
})
