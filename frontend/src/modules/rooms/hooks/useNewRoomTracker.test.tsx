import { act, renderHook, waitFor } from '@testing-library/react'

import { db, mockTiming } from '@/mocks'
import { http as httpClient } from '@/shared/http'
import { authorizeMockApi, http, HttpResponse, mockServer, setupMockApi } from '@/test/mockApi'

import { roomService } from '../services'
import { useNewRoomTracker } from './useNewRoomTracker'

setupMockApi()
const settleMs = mockTiming.settleMs
beforeEach(() => {
  authorizeMockApi()
  mockTiming.settleMs = 10
})
afterEach(() => {
  mockTiming.settleMs = settleMs
})

const newRoom = (price = 4000) =>
  roomService.createRoom({ branchId: 'b-dalat', name: 'Garden Twin', type: 'DOUBLE', capacity: 2, amenities: [], nightlyRate: { amount: price, currency: 'USD' }, units: 2 }, 'key-1')

const photo = (name: string) => new File(['a'], name, { type: 'image/jpeg' })

describe('useNewRoomTracker', () => {
  it('waits until the room is on sale, then adds its photos in order', async () => {
    const uploaded: string[] = []
    mockServer.events.on('request:start', async ({ request }) => {
      if (request.method === 'POST' && request.url.endsWith('/images')) uploaded.push(((await request.clone().formData()).get('file') as File).name)
    })
    const room = await newRoom()
    const { result } = renderHook(() => useNewRoomTracker({ intervalMs: 20 }))
    const files = [new File(['a'], 'one.jpg', { type: 'image/jpeg' }), new File(['b'], 'two.png', { type: 'image/png' })]
    act(() => void result.current.track(room, files))
    expect(result.current.rooms[0]?.stage).toBe('setting-up')
    await waitFor(() => expect(result.current.rooms[0]).toMatchObject({ stage: 'on-sale', photosAdded: 2, photosFailed: [] }))
    expect(uploaded).toEqual(['one.jpg', 'two.png'])
    mockServer.events.removeAllListeners()
  })

  it('reports a room Booking refused', async () => {
    const room = await newRoom(0)
    const { result } = renderHook(() => useNewRoomTracker({ intervalMs: 20 }))
    act(() => void result.current.track(room, []))
    await waitFor(() => expect(result.current.rooms[0]).toMatchObject({ stage: 'refused', room: { status: 'refused' } }))
    expect(result.current.rooms[0]?.room.statusReason).toMatch(/price/)
  })

  it('names photos that couldn’t be added', async () => {
    mockServer.use(http.post('/api/v1/catalogue/rooms/:roomId/images', () => HttpResponse.json({ code: 'PAYLOAD_TOO_LARGE', message: 'Too big' }, { status: 413 })))
    const room = await newRoom()
    const { result } = renderHook(() => useNewRoomTracker({ intervalMs: 20 }))
    act(() => void result.current.track(room, [new File(['a'], 'lobby.jpg', { type: 'image/jpeg' })]))
    await waitFor(() => expect(result.current.rooms[0]).toMatchObject({ stage: 'on-sale', photosAdded: 0, photosFailed: ['lobby.jpg'] }))
  })

  it('says the room is still being set up when it can’t be read', async () => {
    mockServer.use(http.get('/api/v1/catalogue/rooms/:roomId', () => HttpResponse.json({ code: 'INTERNAL', message: 'Boom' }, { status: 500 })))
    const room = await newRoom()
    const { result } = renderHook(() => useNewRoomTracker({ intervalMs: 20 }))
    act(() => void result.current.track(room, []))
    await waitFor(() => expect(result.current.rooms[0]).toMatchObject({ stage: 'still-setting-up', room: { id: room.id } }))
  })

  it('says the room is still being set up when it settles in neither state', async () => {
    const room = await newRoom()
    mockServer.use(
      http.get('/api/v1/catalogue/rooms/:roomId', () => {
        const stored = db.rooms.find((entry) => entry.roomId === room.id)!
        return HttpResponse.json({ ...stored, status: 'ARCHIVE_PENDING' })
      }),
    )
    const { result } = renderHook(() => useNewRoomTracker({ intervalMs: 20 }))
    act(() => void result.current.track(room, []))
    await waitFor(() => expect(result.current.rooms[0]).toMatchObject({ stage: 'still-setting-up', room: { status: 'archiving' } }))
  })

  it('says how many photos are left when the room isn’t on sale yet', async () => {
    mockServer.use(http.get('/api/v1/catalogue/rooms/:roomId', () => HttpResponse.json({ code: 'INTERNAL', message: 'Boom' }, { status: 500 })))
    const room = await newRoom()
    const { result } = renderHook(() => useNewRoomTracker({ intervalMs: 20 }))
    act(() => void result.current.track(room, [photo('one.jpg'), photo('two.jpg')]))
    await waitFor(() => expect(result.current.rooms[0]).toMatchObject({ stage: 'still-setting-up', photosLeft: 2 }))
  })

  it('keeps adding the photos when cleared, and takes the room away once it is done', async () => {
    const room = await newRoom()
    const { result } = renderHook(() => useNewRoomTracker({ intervalMs: 20 }))
    act(() => void result.current.track(room, [photo('one.jpg')]))
    act(() => result.current.clear())
    expect(result.current.rooms[0]?.stage).toBe('setting-up')
    await waitFor(() => expect(result.current.rooms[0]).toMatchObject({ stage: 'on-sale', photosAdded: 1 }))
    act(() => result.current.clear())
    expect(result.current.rooms).toEqual([])
  })

  it('follows two rooms at once', async () => {
    const [first, second] = [await newRoom(), await newRoom()]
    const { result } = renderHook(() => useNewRoomTracker({ intervalMs: 20 }))
    act(() => void result.current.track(first, [photo('one.jpg')]))
    act(() => void result.current.track(second, [photo('two.jpg'), photo('three.jpg')]))
    await waitFor(() =>
      expect(result.current.rooms).toMatchObject([
        { stage: 'on-sale', room: { id: first.id }, photosAdded: 1 },
        { stage: 'on-sale', room: { id: second.id }, photosAdded: 2 },
      ]),
    )
  })

  it('still adds the photos after the host leaves the page', async () => {
    const room = await newRoom()
    const { result, unmount } = renderHook(() => useNewRoomTracker({ intervalMs: 20 }))
    act(() => void result.current.track(room, [photo('one.jpg')]))
    unmount()
    await waitFor(() => expect(db.rooms.find((entry) => entry.roomId === room.id)!.images).toHaveLength(1))
  })

  it('gives each photo a minute to upload', async () => {
    const post = vi.spyOn(httpClient, 'post')
    const room = await newRoom()
    const { result } = renderHook(() => useNewRoomTracker({ intervalMs: 20 }))
    act(() => void result.current.track(room, [photo('one.jpg')]))
    await waitFor(() => expect(result.current.rooms[0]?.stage).toBe('on-sale'))
    expect(post).toHaveBeenLastCalledWith(expect.stringMatching(/\/images$/), expect.any(FormData), expect.objectContaining({ timeoutMs: 60_000 }))
    post.mockRestore()
  })
})
