import { act, renderHook, waitFor } from '@testing-library/react'

import { endpoints } from '@/config/endpoints'
import { db } from '@/mocks'
import { authorizeMockApi, http, HttpResponse, mockServer, setupMockApi } from '@/test/mockApi'

import { useRoomDetails } from './useRoomDetails'

setupMockApi()
beforeEach(authorizeMockApi)

async function loaded(roomId = 'r-deluxe') {
  const hook = renderHook(() => useRoomDetails(roomId))
  await waitFor(() => expect(hook.result.current.data).toBeDefined())
  return hook
}

describe('useRoomDetails (PP-ROOM-S03)', () => {
  it('reads the room with Booking’s price and units', async () => {
    const { result } = await loaded()
    expect(result.current.data).toMatchObject({ id: 'r-deluxe', name: 'Deluxe Double' })
    expect(result.current.status).toBe('success')
  })

  it('shows what a save stored', async () => {
    const { result } = await loaded()
    const saved = { ...result.current.data!, name: 'Deluxe Double Plus', version: result.current.data!.version + 1 }
    act(() => result.current.applySaved(saved))
    expect(result.current.data).toMatchObject({ name: 'Deluxe Double Plus', version: saved.version })
  })

  it('takes the photos and version after a photo change', async () => {
    const { result } = await loaded()
    const photos = result.current.data!.photos.slice(1)
    act(() => result.current.applyPhotos(photos, 42))
    expect(result.current.data).toMatchObject({ photos, version: 42 })
  })

  it('reloads the latest room after a conflict and hands it back', async () => {
    const { result } = await loaded()
    db.rooms.find((room) => room.roomId === 'r-deluxe')!.name = 'Changed elsewhere'
    let latest: Awaited<ReturnType<typeof result.current.reload>>
    await act(async () => {
      latest = await result.current.reload()
    })
    expect(latest!).toMatchObject({ name: 'Changed elsewhere' })
    expect(result.current.data?.name).toBe('Changed elsewhere')
    expect(result.current.reloading).toBe(false)
  })

  it('hands back nothing when the reload fails, and keeps what it had', async () => {
    const { result } = await loaded()
    mockServer.use(http.get(`${endpoints.catalogue.rooms}/:roomId`, () => HttpResponse.json({ code: 'INTERNAL', message: 'Boom' }, { status: 500 })))
    let latest: unknown = 'unset'
    await act(async () => {
      latest = await result.current.reload()
    })
    expect(latest).toBeUndefined()
    expect(result.current.data?.name).toBe('Deluxe Double')
    expect(result.current.reloading).toBe(false)
  })

  it('takes only the price when it could be read after all', async () => {
    const room = db.rooms.find((entry) => entry.roomId === 'r-deluxe')!
    room.sellable = null
    const { result } = await loaded()
    expect(result.current.data?.sellable).toBeNull()
    const sellable = { pricePerNight: { amount: 4550, currency: 'USD' }, units: 2, discount: null, asOf: '2026-12-30T05:00:00Z' }
    act(() => result.current.applyPrice(sellable))
    expect(result.current.data).toMatchObject({ name: 'Deluxe Double', version: 1, sellable })
  })

  it('reports a room that is not in the catalogue', async () => {
    const { result } = renderHook(() => useRoomDetails('r-nope'))
    await waitFor(() => expect(result.current.status).toBe('error'))
    expect(result.current.error?.title).toBe('This room isn’t in your catalogue')
  })
})
