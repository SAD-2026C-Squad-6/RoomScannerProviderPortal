import { act, renderHook } from '@testing-library/react'

import { endpoints } from '@/config/endpoints'
import { db } from '@/mocks'
import { authorizeMockApi, http, HttpResponse, mockServer, setupMockApi } from '@/test/mockApi'

import { useAddRoom, type AddRoomValues } from './useAddRoom'

setupMockApi()
beforeEach(authorizeMockApi)

const png = (name: string) => new File([new Uint8Array(32)], name, { type: 'image/png' })

function setup(branchId: string | null = 'b-dalat') {
  const onSaved = vi.fn()
  const hook = renderHook(() => useAddRoom({ branchId, onSaved }))
  return { onSaved, ...hook }
}

function fill(result: { current: ReturnType<typeof useAddRoom> }, values: Partial<AddRoomValues>) {
  act(() => result.current.form.setValues(values))
}

async function submit(result: { current: ReturnType<typeof useAddRoom> }) {
  await act(async () => {
    await result.current.form.handleSubmit()
  })
}

describe('useAddRoom (PP-ROOM-S02, S05, S06)', () => {
  it('starts in the viewed branch with sensible defaults', () => {
    const { result } = setup()
    expect(result.current.form.values).toEqual({ branchId: 'b-dalat', name: '', type: 'DOUBLE', capacity: '2', price: '', units: '1', amenities: [] })
  })

  it('checks every field before sending anything', async () => {
    const { result, onSaved } = setup(null)
    fill(result, { name: ' ', capacity: '0', price: 'abc', units: '51' })
    await submit(result)
    expect(result.current.form.errors).toEqual({
      branchId: 'Choose the branch this room is in.',
      name: 'Give the room a name.',
      capacity: '1 to 20 guests.',
      price: 'From $1 to $10,000.',
      units: '1 to 50.',
    })
    expect(onSaved).not.toHaveBeenCalled()
  })

  it('limits the name length and the price range', async () => {
    const { result } = setup()
    fill(result, { name: 'x'.repeat(81), price: '10001', capacity: '2.5' })
    await submit(result)
    expect(result.current.form.errors).toMatchObject({ name: 'Keep it under 80 characters.', price: 'From $1 to $10,000.', capacity: '1 to 20 guests.' })
  })

  it('saves the room in minor units and hands over the photos in the order shown', async () => {
    const { result, onSaved } = setup()
    fill(result, { name: '  Garden Twin ', type: 'SINGLE_TWIN', capacity: '2', price: '45.50', units: '3', amenities: ['FREE_WIFI'] })
    act(() => result.current.addPhotos([png('one.png'), png('two.png'), png('three.png')]))
    expect(result.current.photos.map((photo) => photo.alt)).toEqual(['one.png', 'two.png', 'three.png'])
    act(() => result.current.movePhoto(result.current.photos[2]!, 0))
    act(() => result.current.removePhoto(result.current.photos[2]!))
    await submit(result)

    expect(onSaved).toHaveBeenCalledTimes(1)
    const [room, files] = onSaved.mock.calls[0]! as [{ id: string; name: string }, File[]]
    expect(room.name).toBe('Garden Twin')
    expect(files.map((file) => file.name)).toEqual(['three.png', 'one.png'])
    const stored = db.rooms.find((entry) => entry.roomId === room.id)
    expect(stored).toMatchObject({ roomType: 'SINGLE_TWIN', capacity: 2, amenities: ['FREE_WIFI'] })
  })

  it('turns away files that are not images, and ignores moving a photo that is gone', () => {
    const { result } = setup()
    act(() => result.current.addPhotos([new File(['GIF89a'], 'clip.gif', { type: 'image/gif' }), png('ok.png')]))
    expect(result.current.photoErrors).toHaveLength(1)
    expect(result.current.photoErrors[0]).toMatch(/clip\.gif/)
    expect(result.current.photos).toHaveLength(1)
    const photos = result.current.photos
    act(() => result.current.movePhoto({ id: 'missing', url: 'blob:x', alt: 'x' }, 0))
    expect(result.current.photos).toBe(photos)
    act(() => result.current.removePhoto(result.current.photos[0]!))
    expect(result.current.photoErrors).toEqual([])
    expect(result.current.photos).toEqual([])
  })

  it('shows what the Catalogue refused', async () => {
    mockServer.use(
      http.post(`${endpoints.catalogue.branches}/:branchId/rooms`, () =>
        HttpResponse.json({ code: 'INVALID_REQUEST', message: 'Some details are not valid.', details: [{ field: 'name', issue: 'Already used in this branch.' }] }, { status: 400 }),
      ),
    )
    const { result, onSaved } = setup()
    fill(result, { name: 'Deluxe Double', price: '120' })
    await submit(result)
    expect(onSaved).not.toHaveBeenCalled()
    expect(result.current.form.errors.name).toBe('Already used in this branch.')
    expect(result.current.form.submitting).toBe(false)
  })

  it('shows a refused price and refused units under their fields', async () => {
    const refuse = (field: string, issue: string) =>
      mockServer.use(http.post(`${endpoints.catalogue.branches}/:branchId/rooms`, () => HttpResponse.json({ code: 'INVALID_REQUEST', message: 'Refused.', details: [{ field, issue }] }, { status: 422 })))
    const { result } = setup()
    fill(result, { name: 'Garden Twin', price: '45' })
    for (const [field, shownUnder] of [
      ['sellable.nightlyRate.amount', 'price'],
      ['sellable.nightlyRate.currency', 'price'],
      ['sellable.baseQuantity', 'units'],
    ] as const) {
      refuse(field, 'Not this one.')
      await submit(result)
      expect(result.current.form.errors).toEqual({ [shownUnder]: 'Not this one.' })
    }
  })

  it('sends the same key when the room is saved again after a lost reply', async () => {
    const keys: (string | null)[] = []
    mockServer.use(
      http.post(`${endpoints.catalogue.branches}/:branchId/rooms`, ({ request }) => {
        keys.push(request.headers.get('Idempotency-Key'))
        return keys.length === 1 ? HttpResponse.error() : undefined
      }),
    )
    const { result, onSaved } = setup()
    fill(result, { name: 'Garden Twin', price: '45' })
    await submit(result)
    expect(onSaved).not.toHaveBeenCalled()
    await submit(result)
    expect(onSaved).toHaveBeenCalledTimes(1)
    expect(keys[0]).toMatch(/^[0-9a-f]{32}$/)
    expect(keys[1]).toBe(keys[0])
  })

  it('says so when an earlier try had already saved the room with other details', async () => {
    mockServer.use(http.post(`${endpoints.catalogue.branches}/:branchId/rooms`, () => HttpResponse.json({ code: 'VERSION_CONFLICT', message: 'Reused.', details: [] }, { status: 409 })))
    const { result } = setup()
    fill(result, { name: 'Garden Twin', price: '45' })
    await submit(result)
    expect(result.current.form.formError).toBe('This room was already saved with the details you entered first. Reload the page to see it.')
  })

  it('lets the photo previews go when the form closes', () => {
    const revoke = vi.spyOn(URL, 'revokeObjectURL')
    const { result, unmount } = setup()
    act(() => result.current.addPhotos([png('one.png'), png('two.png')]))
    const urls = result.current.photos.map((photo) => photo.url)
    unmount()
    expect(revoke.mock.calls.map(([url]) => url)).toEqual(expect.arrayContaining(urls))
    revoke.mockRestore()
  })
})
