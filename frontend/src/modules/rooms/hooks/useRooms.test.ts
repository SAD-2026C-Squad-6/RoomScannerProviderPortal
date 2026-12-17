import { act, renderHook, waitFor } from '@testing-library/react'

import { apiError, BRANCH_ID, deferred, makeRoom } from '@/test/fixtures/rooms'

import { listRooms, type RoomPage } from '../services'
import { useRooms } from './useRooms'

vi.mock('../services', async (importActual) => ({ ...(await importActual<typeof import('../services')>()), listRooms: vi.fn() }))

const list = vi.mocked(listRooms)
const roomA = makeRoom({ id: 'a', name: 'A' })
const roomB = makeRoom({ id: 'b', name: 'B' })

beforeEach(() => vi.clearAllMocks())

describe('useRooms', () => {
  it('loads the first page for the branch', async () => {
    list.mockResolvedValue({ rooms: [roomA], nextCursor: null })
    const { result } = renderHook(() => useRooms(BRANCH_ID))

    expect(result.current.status).toBe('loading')
    await waitFor(() => expect(result.current.status).toBe('success'))
    expect(result.current.rooms).toEqual([roomA])
    expect(result.current.hasMore).toBe(false)
    expect(list).toHaveBeenCalledWith({ branchId: BRANCH_ID }, expect.any(AbortSignal))
  })

  it('shows an error message and recovers on reload', async () => {
    list.mockRejectedValueOnce(apiError('SERVICE_UNAVAILABLE', 503)).mockResolvedValueOnce({ rooms: [roomA], nextCursor: null })
    const { result } = renderHook(() => useRooms(null))

    await waitFor(() => expect(result.current.status).toBe('error'))
    expect(result.current.error).toBe('The service didn’t answer. Try again in a minute.')

    act(() => result.current.reload())
    expect(result.current.status).toBe('loading')
    await waitFor(() => expect(result.current.rooms).toEqual([roomA]))
  })

  it('appends the next page and skips rooms it already has', async () => {
    list.mockResolvedValueOnce({ rooms: [roomA], nextCursor: 'c2' }).mockResolvedValueOnce({ rooms: [roomA, roomB], nextCursor: null })
    const { result } = renderHook(() => useRooms(null))
    await waitFor(() => expect(result.current.hasMore).toBe(true))

    act(() => result.current.loadMore())
    expect(result.current.loadingMore).toBe(true)
    await waitFor(() => expect(result.current.loadingMore).toBe(false))

    expect(list).toHaveBeenLastCalledWith({ branchId: null, cursor: 'c2' }, expect.any(AbortSignal))
    expect(result.current.rooms.map((room) => room.id)).toEqual(['a', 'b'])
    expect(result.current.hasMore).toBe(false)
  })

  it('keeps the loaded rooms when "load more" fails', async () => {
    list.mockResolvedValueOnce({ rooms: [roomA], nextCursor: 'c2' }).mockRejectedValueOnce(apiError('NETWORK_ERROR', 0))
    const { result } = renderHook(() => useRooms(null))
    await waitFor(() => expect(result.current.hasMore).toBe(true))

    act(() => result.current.loadMore())
    await waitFor(() => expect(result.current.loadMoreError).not.toBeNull())
    expect(result.current.loadMoreError).toMatch(/connection/)
    expect(result.current.rooms).toEqual([roomA])
  })

  it('does nothing on loadMore without a next page', async () => {
    list.mockResolvedValue({ rooms: [roomA], nextCursor: null })
    const { result } = renderHook(() => useRooms(null))
    await waitFor(() => expect(result.current.status).toBe('success'))
    act(() => result.current.loadMore())
    expect(list).toHaveBeenCalledTimes(1)
  })

  it('starts over when the branch changes and ignores the old answer', async () => {
    const slow = deferred<RoomPage>()
    list.mockReturnValueOnce(slow.promise).mockResolvedValueOnce({ rooms: [roomB], nextCursor: null })
    const { result, rerender } = renderHook(({ branch }) => useRooms(branch), { initialProps: { branch: 'one' as string | null } })

    rerender({ branch: 'two' })
    await waitFor(() => expect(result.current.rooms).toEqual([roomB]))
    await act(async () => slow.resolve({ rooms: [roomA], nextCursor: null }))
    expect(result.current.rooms).toEqual([roomB])
  })

  it('replaces one room after an edit', async () => {
    list.mockResolvedValue({ rooms: [roomA, roomB], nextCursor: null })
    const { result } = renderHook(() => useRooms(null))
    await waitFor(() => expect(result.current.status).toBe('success'))

    act(() => result.current.replaceRoom({ ...roomA, amenities: ['KITCHEN'], version: 9 }))
    expect(result.current.rooms[0]).toMatchObject({ id: 'a', amenities: ['KITCHEN'], version: 9 })
    expect(result.current.rooms[1]).toBe(roomB)
  })
})
