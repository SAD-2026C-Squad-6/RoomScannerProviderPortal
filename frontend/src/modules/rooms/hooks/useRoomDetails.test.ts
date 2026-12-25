import { act, renderHook, waitFor } from '@testing-library/react'

import { apiError, makeRoom, ROOM_ID } from '@/test/fixtures/rooms'

import { getRoom } from '../services'
import { useRoomDetails } from './useRoomDetails'

vi.mock('../services', async (importActual) => ({ ...(await importActual<typeof import('../services')>()), getRoom: vi.fn() }))

beforeEach(() => vi.clearAllMocks())

describe('useRoomDetails', () => {
  it('loads the room by ID', async () => {
    const room = makeRoom({ sellable: null })
    vi.mocked(getRoom).mockResolvedValue(room)
    const { result } = renderHook(() => useRoomDetails(ROOM_ID))

    expect(result.current.status).toBe('loading')
    await waitFor(() => expect(result.current.room).toEqual(room))
    expect(getRoom).toHaveBeenCalledWith(ROOM_ID, expect.any(AbortSignal))
    expect(result.current.error).toBeNull()
  })

  it('explains a 404 (missing or archived)', async () => {
    vi.mocked(getRoom).mockRejectedValue(apiError('NOT_FOUND', 404))
    const { result } = renderHook(() => useRoomDetails('gone'))
    await waitFor(() => expect(result.current.status).toBe('error'))
    expect(result.current.error).toBe('This room isn’t in your catalogue. The link may be wrong, or the room belongs to another account.')
    expect(result.current.notFound).toBe(true)
  })

  it('loads nothing without a room ID', () => {
    const { result } = renderHook(() => useRoomDetails(null))
    expect(result.current.status).toBe('idle')
    expect(getRoom).not.toHaveBeenCalled()
  })

  it('merges an edit into the open room and returns the merged room', async () => {
    vi.mocked(getRoom).mockResolvedValue(makeRoom())
    const { result } = renderHook(() => useRoomDetails(ROOM_ID))
    await waitFor(() => expect(result.current.status).toBe('success'))

    let merged
    act(() => {
      merged = result.current.applyChange({ amenities: ['KITCHEN'], version: 4 })
    })
    expect(merged).toMatchObject({ amenities: ['KITCHEN'], version: 4, name: 'Deluxe Sea View' })
    expect(result.current.room?.version).toBe(4)
  })

  it('ignores edits before the room has loaded', () => {
    vi.mocked(getRoom).mockReturnValue(new Promise(() => {}))
    const { result } = renderHook(() => useRoomDetails(ROOM_ID))
    expect(result.current.applyChange({ version: 9 })).toBeUndefined()
  })
})
