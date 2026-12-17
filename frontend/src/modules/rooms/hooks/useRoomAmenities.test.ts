import { act, renderHook, waitFor } from '@testing-library/react'

import { apiError, deferred, makeRoom } from '@/test/fixtures/rooms'

import { updateRoomAmenities, type Room } from '../services'
import { useRoomAmenities } from './useRoomAmenities'

vi.mock('../services', async (importActual) => ({ ...(await importActual<typeof import('../services')>()), updateRoomAmenities: vi.fn() }))

const update = vi.mocked(updateRoomAmenities)

beforeEach(() => vi.clearAllMocks())

function setup(room: Room = makeRoom()) {
  const onSaved = vi.fn()
  const hook = renderHook(({ current }) => useRoomAmenities(current, onSaved), { initialProps: { current: room } })
  return { ...hook, onSaved }
}

describe('useRoomAmenities', () => {
  it('starts from the saved amenities, not dirty', () => {
    const { result } = setup()
    expect(result.current.selected).toEqual(['FREE_WIFI'])
    expect(result.current.isDirty).toBe(false)
    expect(result.current.canEdit).toBe(true)
  })

  it('saves the new set with the room version and reports the saved room', async () => {
    const saved = makeRoom({ amenities: ['FREE_WIFI', 'KITCHEN'], version: 4 })
    update.mockResolvedValue(saved)
    const { result, onSaved, rerender } = setup()

    act(() => result.current.setSelected(['FREE_WIFI', 'KITCHEN']))
    expect(result.current.isDirty).toBe(true)
    await act(() => result.current.save())

    expect(update).toHaveBeenCalledWith(saved.id, ['FREE_WIFI', 'KITCHEN'], 3)
    expect(onSaved).toHaveBeenCalledWith(saved)
    rerender({ current: saved })
    expect(result.current.status).toBe('saved')
    expect(result.current.isDirty).toBe(false)
  })

  it('treats the same set in another order as unchanged', () => {
    const { result } = setup(makeRoom({ amenities: ['FREE_WIFI', 'KITCHEN'] }))
    act(() => result.current.setSelected(['KITCHEN', 'FREE_WIFI']))
    expect(result.current.isDirty).toBe(false)
  })

  it('does not send a request when nothing changed', async () => {
    const { result } = setup()
    await act(() => result.current.save())
    expect(update).not.toHaveBeenCalled()
  })

  it('cannot edit a room that is not active', async () => {
    const { result } = setup(makeRoom({ status: 'ARCHIVE_PENDING' }))
    expect(result.current.canEdit).toBe(false)
    act(() => result.current.setSelected([]))
    await act(() => result.current.save())
    expect(update).not.toHaveBeenCalled()
  })

  it('shows "Saving" while the request runs and ignores a second save', async () => {
    const pending = deferred<Room>()
    update.mockReturnValue(pending.promise)
    const { result } = setup()
    act(() => result.current.setSelected([]))

    act(() => void result.current.save())
    expect(result.current.status).toBe('saving')
    act(() => void result.current.save())
    expect(update).toHaveBeenCalledTimes(1)

    await act(async () => pending.resolve(makeRoom({ amenities: [], version: 4 })))
  })

  it('flags a version conflict so the room can be reloaded, keeping the user’s choice', async () => {
    update.mockRejectedValue(apiError('VERSION_CONFLICT', 409))
    const { result } = setup()
    act(() => result.current.setSelected([]))
    await act(() => result.current.save())

    expect(result.current.status).toBe('error')
    expect(result.current.isConflict).toBe(true)
    expect(result.current.error).toMatch(/Someone saved this room while you were editing/)
    expect(result.current.selected).toEqual([])
  })

  it('shows a server validation issue', async () => {
    update.mockRejectedValue(apiError('INVALID_REQUEST', 422, 'Some fields are invalid.', [{ field: 'amenities', issue: 'Unknown amenity SAUNA.' }]))
    const { result } = setup()
    act(() => result.current.setSelected(['SAUNA']))
    await act(() => result.current.save())
    expect(result.current.error).toBe('Unknown amenity SAUNA.')
    expect(result.current.isConflict).toBe(false)
  })

  it('undoes unsaved changes', () => {
    const { result } = setup()
    act(() => result.current.setSelected(['KITCHEN']))
    act(() => result.current.reset())
    expect(result.current.selected).toEqual(['FREE_WIFI'])
  })

  it('starts a fresh draft when the room is reloaded with a new version', () => {
    const { result, rerender } = setup()
    act(() => result.current.setSelected(['KITCHEN']))
    rerender({ current: makeRoom({ amenities: ['PETS_ALLOWED'], version: 8 }) })
    expect(result.current.selected).toEqual(['PETS_ALLOWED'])
  })

  it('does not update state after unmount', async () => {
    const pending = deferred<Room>()
    update.mockReturnValue(pending.promise)
    const { result, unmount, onSaved } = setup()
    act(() => result.current.setSelected([]))
    act(() => void result.current.save())
    unmount()
    await act(async () => pending.resolve(makeRoom()))
    await waitFor(() => expect(onSaved).not.toHaveBeenCalled())
  })
})
