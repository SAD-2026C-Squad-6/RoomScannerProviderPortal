import { act, renderHook, waitFor } from '@testing-library/react'

import { apiError, ROOM_ID } from '@/test/fixtures/rooms'

import { getRoomAvailability } from '../services'
import { availabilityLevel, useRoomAvailability } from './useRoomAvailability'

vi.mock('../services', async (importActual) => ({ ...(await importActual<typeof import('../services')>()), getRoomAvailability: vi.fn() }))

const fetchAvailability = vi.mocked(getRoomAvailability)
const now = () => new Date(2027, 3, 12) // 12 April 2027, local time

beforeEach(() => vi.clearAllMocks())

describe('availabilityLevel', () => {
  it('classifies nights by remaining share', () => {
    expect(availabilityLevel(undefined)).toBe('unknown')
    expect(availabilityLevel({ available: 0, total: 0 })).toBe('unknown')
    expect(availabilityLevel({ available: 0, total: 4 })).toBe('none')
    expect(availabilityLevel({ available: 1, total: 4 })).toBe('low')
    expect(availabilityLevel({ available: 2, total: 4 })).toBe('open')
  })
})

describe('useRoomAvailability', () => {
  it('loads the current month as [first, first of next month)', async () => {
    fetchAvailability.mockResolvedValue({ from: '2027-04-01', to: '2027-05-01', nights: { '2027-04-12': { available: 1, total: 4 } } })
    const { result } = renderHook(() => useRoomAvailability(ROOM_ID, now))

    expect(result.current.month).toBe('2027-04-01')
    expect(result.current.today).toBe('2027-04-12')
    expect(result.current.status).toBe('loading')
    await waitFor(() => expect(result.current.status).toBe('success'))

    expect(fetchAvailability).toHaveBeenCalledWith(ROOM_ID, '2027-04-01', '2027-05-01', expect.any(AbortSignal))
    expect(result.current.night('2027-04-12')).toEqual({ available: 1, total: 4 })
    expect(result.current.level('2027-04-12')).toBe('low')
    expect(result.current.level('2027-04-13')).toBe('unknown')
  })

  it('fetches another month when the month changes, never before this month', async () => {
    fetchAvailability.mockResolvedValue({ from: '', to: '', nights: {} })
    const { result } = renderHook(() => useRoomAvailability(ROOM_ID, now))

    act(() => result.current.setMonth('2027-06-15'))
    expect(result.current.month).toBe('2027-06-01')
    await waitFor(() => expect(fetchAvailability).toHaveBeenLastCalledWith(ROOM_ID, '2027-06-01', '2027-07-01', expect.any(AbortSignal)))

    act(() => result.current.setMonth('2026-01-01'))
    expect(result.current.month).toBe('2027-04-01')
  })

  it('explains that availability is not offered yet when the endpoint is missing', async () => {
    fetchAvailability.mockRejectedValue(apiError('NOT_FOUND', 404))
    const { result } = renderHook(() => useRoomAvailability(ROOM_ID, now))
    await waitFor(() => expect(result.current.status).toBe('error'))
    expect(result.current.notOffered).toBe(true)
    expect(result.current.error).toMatch(/not available yet/)
  })

  it('reports an outage with a retry', async () => {
    fetchAvailability.mockRejectedValueOnce(apiError('SERVICE_UNAVAILABLE', 503)).mockResolvedValueOnce({ from: '', to: '', nights: {} })
    const { result } = renderHook(() => useRoomAvailability(ROOM_ID, now))
    await waitFor(() => expect(result.current.error).toBe('The service didn’t answer. Try again in a minute.'))
    expect(result.current.notOffered).toBe(false)

    act(() => result.current.reload())
    await waitFor(() => expect(result.current.status).toBe('success'))
    expect(result.current.error).toBeNull()
  })
})
