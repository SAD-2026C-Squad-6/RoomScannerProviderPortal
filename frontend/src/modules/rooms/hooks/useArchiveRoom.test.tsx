import { act, renderHook, waitFor } from '@testing-library/react'

import { endpoints } from '@/config/endpoints'
import { db, mockTiming } from '@/mocks'
import { authorizeMockApi, http, HttpResponse, mockServer, setupMockApi } from '@/test/mockApi'

import { useArchiveRoom } from './useArchiveRoom'

setupMockApi()
const settleMs = mockTiming.settleMs
beforeEach(() => {
  authorizeMockApi()
  mockTiming.settleMs = 10
})
afterEach(() => {
  mockTiming.settleMs = settleMs
})

describe('useArchiveRoom (PP-ROOM-S04)', () => {
  it('asks first, and can be called off', () => {
    const { result } = renderHook(() => useArchiveRoom('r-attic', { onArchived: vi.fn() }))
    expect(result.current.state).toBe('idle')
    act(() => result.current.ask())
    expect(result.current.state).toBe('confirming')
    act(() => result.current.cancel())
    expect(result.current.state).toBe('idle')
  })

  it('follows a pending archive until the room is in the archive', async () => {
    const onArchived = vi.fn()
    const { result } = renderHook(() => useArchiveRoom('r-attic', { onArchived, intervalMs: 15 }))
    act(() => void result.current.archive())
    expect(result.current.state).toBe('archiving')
    await waitFor(() => {
      expect(onArchived).toHaveBeenCalledTimes(1)
      expect(result.current.state).toBe('idle')
    })
    expect(onArchived.mock.calls[0]![0]).toMatchObject({ id: 'r-attic', name: 'Attic Single' })
    expect(db.rooms.some((room) => room.roomId === 'r-attic')).toBe(false)
  })

  it('finishes at once when the room was already archived', async () => {
    const onArchived = vi.fn()
    const { result } = renderHook(() => useArchiveRoom('r-old-loft', { onArchived }))
    await act(async () => {
      await result.current.archive()
    })
    expect(onArchived.mock.calls[0]![0]).toMatchObject({ id: 'r-old-loft' })
  })

  it('leaves the archive to finish by itself when Booking takes too long', async () => {
    const room = db.rooms.find((entry) => entry.roomId === 'r-attic')!
    mockServer.use(http.post(`${endpoints.catalogue.rooms}/:roomId/archive`, () => HttpResponse.json({ ...room, status: 'ARCHIVE_PENDING' }, { status: 202 })))
    const onArchived = vi.fn()
    // An interval longer than the whole wait, so it gives up after the first look
    const { result } = renderHook(() => useArchiveRoom('r-attic', { onArchived, intervalMs: 60_000 }))
    await act(async () => {
      await result.current.archive()
    })
    expect(result.current.state).toBe('pending')
    expect(onArchived).not.toHaveBeenCalled()
  })

  it('says so when the archive fails', async () => {
    mockServer.use(http.post(`${endpoints.catalogue.rooms}/:roomId/archive`, () => HttpResponse.json({ code: 'INTERNAL', message: 'Boom' }, { status: 500 })))
    const onArchived = vi.fn()
    const { result } = renderHook(() => useArchiveRoom('r-attic', { onArchived }))
    await act(async () => {
      await result.current.archive()
    })
    expect(result.current.state).toBe('failed')
    expect(onArchived).not.toHaveBeenCalled()
  })

  it('stops following the archive when the page closes', async () => {
    mockTiming.settleMs = 100
    const onArchived = vi.fn()
    const { result, unmount } = renderHook(() => useArchiveRoom('r-attic', { onArchived, intervalMs: 20 }))
    act(() => void result.current.archive())
    await waitFor(() => expect(db.rooms.find((room) => room.roomId === 'r-attic')?.status).toBe('ARCHIVE_PENDING'))
    unmount()
    await waitFor(() => expect(db.rooms.some((room) => room.roomId === 'r-attic')).toBe(false))
    await new Promise((resolve) => setTimeout(resolve, 60))
    expect(onArchived).not.toHaveBeenCalled()
  })
})
