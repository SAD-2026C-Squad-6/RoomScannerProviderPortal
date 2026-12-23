import { act, renderHook, waitFor } from '@testing-library/react'

import { db, mockTiming } from '@/mocks'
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
  roomService.createRoom({ branchId: 'b-dalat', name: 'Garden Twin', type: 'DOUBLE', capacity: 2, amenities: [], nightlyRate: { amount: price, currency: 'USD' }, units: 2 })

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
    expect(result.current.progress?.stage).toBe('setting-up')
    await waitFor(() => expect(result.current.progress).toMatchObject({ stage: 'on-sale', photosAdded: 2, photosFailed: [] }))
    expect(uploaded).toEqual(['one.jpg', 'two.png'])
    mockServer.events.removeAllListeners()
  })

  it('reports a room Booking refused', async () => {
    const room = await newRoom(0)
    const { result } = renderHook(() => useNewRoomTracker({ intervalMs: 20 }))
    act(() => void result.current.track(room, []))
    await waitFor(() => expect(result.current.progress).toMatchObject({ stage: 'refused', room: { status: 'refused' } }))
    expect(result.current.progress?.room.statusReason).toMatch(/price/)
  })

  it('names photos that couldn’t be added', async () => {
    mockServer.use(http.post('/api/v1/catalogue/rooms/:roomId/images', () => HttpResponse.json({ code: 'PAYLOAD_TOO_LARGE', message: 'Too big' }, { status: 413 })))
    const room = await newRoom()
    const { result } = renderHook(() => useNewRoomTracker({ intervalMs: 20 }))
    act(() => void result.current.track(room, [new File(['a'], 'lobby.jpg', { type: 'image/jpeg' })]))
    await waitFor(() => expect(result.current.progress).toMatchObject({ stage: 'on-sale', photosAdded: 0, photosFailed: ['lobby.jpg'] }))
  })

  it('says the room is still being set up when it can’t be read', async () => {
    mockServer.use(http.get('/api/v1/catalogue/rooms/:roomId', () => HttpResponse.json({ code: 'INTERNAL', message: 'Boom' }, { status: 500 })))
    const room = await newRoom()
    const { result } = renderHook(() => useNewRoomTracker({ intervalMs: 20 }))
    act(() => void result.current.track(room, []))
    await waitFor(() => expect(result.current.progress).toMatchObject({ stage: 'still-setting-up', room: { id: room.id } }))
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
    await waitFor(() => expect(result.current.progress).toMatchObject({ stage: 'still-setting-up', room: { status: 'archiving' } }))
  })

  it('stops following the room when cleared', async () => {
    const room = await newRoom()
    const { result } = renderHook(() => useNewRoomTracker({ intervalMs: 20 }))
    act(() => void result.current.track(room, [new File(['a'], 'one.jpg', { type: 'image/jpeg' })]))
    expect(result.current.progress?.stage).toBe('setting-up')
    act(() => result.current.clear())
    expect(result.current.progress).toBeNull()
    await new Promise((resolve) => setTimeout(resolve, 80))
    expect(result.current.progress).toBeNull()
  })
})
