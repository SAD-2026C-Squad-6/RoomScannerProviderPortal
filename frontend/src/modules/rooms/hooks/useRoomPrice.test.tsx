import { act, renderHook } from '@testing-library/react'

import { endpoints } from '@/config/endpoints'
import { db } from '@/mocks'
import { authorizeMockApi, http, HttpResponse, mockServer, setupMockApi } from '@/test/mockApi'

import { useRoomPrice } from './useRoomPrice'

setupMockApi()
beforeEach(authorizeMockApi)

function setup() {
  const onFound = vi.fn()
  return { onFound, ...renderHook(() => useRoomPrice('r-deluxe', { onFound })) }
}

describe('useRoomPrice (PP-ROOM-S03)', () => {
  it('hands over the price once it can be read', async () => {
    const { result, onFound } = setup()
    await act(() => result.current.refresh())
    expect(onFound).toHaveBeenCalledWith(expect.objectContaining({ pricePerNight: { amount: 15556, currency: 'USD' }, units: 6 }))
    expect(result.current.state).toBe('idle')
  })

  it('says when the price is still missing', async () => {
    db.rooms.find((room) => room.roomId === 'r-deluxe')!.sellable = null
    const { result, onFound } = setup()
    await act(() => result.current.refresh())
    expect(result.current.state).toBe('still-missing')
    expect(onFound).not.toHaveBeenCalled()
  })

  it('says the same when the Catalogue can’t be reached', async () => {
    mockServer.use(http.get(`${endpoints.catalogue.rooms}/:roomId`, () => HttpResponse.json({ code: 'INTERNAL', message: 'Boom' }, { status: 500 })))
    const { result, onFound } = setup()
    await act(() => result.current.refresh())
    expect(result.current.state).toBe('still-missing')
    expect(onFound).not.toHaveBeenCalled()
  })
})
