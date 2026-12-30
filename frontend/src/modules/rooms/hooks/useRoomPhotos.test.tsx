import { act, renderHook } from '@testing-library/react'

import { endpoints } from '@/config/endpoints'
import { authorizeMockApi, http, HttpResponse, mockServer, setupMockApi } from '@/test/mockApi'

import { roomService } from '../services'
import type { Room } from '../types'
import { useRoomPhotos } from './useRoomPhotos'

setupMockApi()
beforeEach(authorizeMockApi)

const imagesPath = `${endpoints.catalogue.rooms}/:roomId/images`
const png = (name: string) => new File([new Uint8Array(64)], name, { type: 'image/png' })

async function setup(roomId: string, change: (room: Room) => Room = (room) => room) {
  const room = change(await roomService.getRoomDetails(roomId))
  const onChanged = vi.fn()
  const onConflict = vi.fn()
  const hook = renderHook(() => useRoomPhotos({ room, onChanged, onConflict }))
  return { room, onChanged, onConflict, ...hook }
}

describe('useRoomPhotos (PP-ROOM-S05)', () => {
  it('lists the room’s photos with their position in the alt text', async () => {
    const { result } = await setup('r-twin')
    expect(result.current.images.map((image) => image.alt)).toEqual(['Photo 1 of Standard Twin', 'Photo 2 of Standard Twin'])
    expect(result.current.busy).toBe(false)
  })

  it('shows the cover in full size and the others as thumbnails', async () => {
    const { result } = await setup('r-twin', (room) => ({
      ...room,
      photos: [
        { id: 'a', thumbnailUrl: 'a-thumb.jpg', fullUrl: 'a-full.jpg' },
        { id: 'b', thumbnailUrl: 'b-thumb.jpg', fullUrl: 'b-full.jpg' },
      ],
    }))
    expect(result.current.images.map((image) => image.url)).toEqual(['a-full.jpg', 'b-thumb.jpg'])
  })

  it('uploads accepted photos one at a time and says how many more fit', async () => {
    const { result, onChanged } = await setup('r-twin')
    await act(async () => {
      await result.current.add([png('a.png'), png('b.png')])
    })
    expect(onChanged).toHaveBeenCalledTimes(2)
    expect(onChanged.mock.calls[1]![0]).toHaveLength(4)
    expect(result.current.note).toBe('2 photos added. You can add 6 more.')
    expect(result.current.errors).toEqual([])
    expect(result.current.busy).toBe(false)
  })

  it('says when the room is full', async () => {
    const { result } = await setup('r-lake')
    await act(async () => {
      await result.current.add([png('a.png'), png('b.png'), png('c.png')])
    })
    expect(result.current.note).toBe('3 photos added. That’s the most a room can have.')
  })

  it('turns away a file that is not an image before uploading anything', async () => {
    const { result, onChanged } = await setup('r-twin')
    await act(async () => {
      await result.current.add([new File(['GIF89a'], 'clip.gif', { type: 'image/gif' })])
    })
    expect(onChanged).not.toHaveBeenCalled()
    expect(result.current.errors).toHaveLength(1)
    expect(result.current.errors[0]).toMatch(/clip\.gif/)
    expect(result.current.note).toBeNull()
  })

  it.each([
    [415, 'UNSUPPORTED_MEDIA_TYPE', 'a.png can’t be read as a JPEG or PNG. The file may be damaged.'],
    [413, 'PAYLOAD_TOO_LARGE', 'a.png is over 5 MB.'],
    [409, 'IMAGE_LIMIT_REACHED', 'a.png wasn’t added. A room can have 10 photos.'],
    [409, 'VERSION_CONFLICT', 'a.png wasn’t added. Photos can be added once the room is on sale.'],
    [500, 'INTERNAL', 'a.png wasn’t added. Try again.'],
  ])('explains a %i refusal and keeps going with the next photo', async (status, code, message) => {
    mockServer.use(http.post(imagesPath, () => HttpResponse.json({ code, message: 'Refused.' }, { status }), { once: true }))
    const { result, onChanged } = await setup('r-twin')
    await act(async () => {
      await result.current.add([png('a.png'), png('b.png')])
    })
    expect(result.current.errors).toEqual([message])
    expect(onChanged).toHaveBeenCalledTimes(1)
    expect(result.current.note).toBe('1 photo added. You can add 7 more.')
  })

  it('sends a photo once more with the same key when the connection drops', async () => {
    const keys: (string | null)[] = []
    mockServer.use(
      http.post(imagesPath, ({ request }) => {
        keys.push(request.headers.get('Idempotency-Key'))
        return keys.length === 1 ? HttpResponse.error() : undefined
      }),
    )
    const { result } = await setup('r-twin')
    await act(async () => {
      await result.current.add([png('a.png'), png('b.png')])
    })
    expect(result.current.errors).toEqual([])
    expect(result.current.note).toBe('2 photos added. You can add 6 more.')
    expect(keys).toHaveLength(3)
    expect(keys[0]).toMatch(/^[0-9a-f]{32}$/)
    expect(keys[1]).toBe(keys[0])
    expect(keys[2]).not.toBe(keys[0])
  })

  it('removes a photo, and says when the next one becomes the cover', async () => {
    const { result, onChanged } = await setup('r-twin')
    await act(async () => {
      await result.current.remove(result.current.images[0]!)
    })
    expect(result.current.note).toBe('Photo removed. 1 of 10 left. The next photo is the cover now.')
    expect(onChanged.mock.calls[0]![0]).toHaveLength(1)

    const later = await setup('r-family')
    await act(async () => {
      await later.result.current.remove(later.result.current.images[2]!)
    })
    expect(later.result.current.note).toBe('Photo removed. 2 of 10 left.')
  })

  it('says when a photo could not be removed', async () => {
    mockServer.use(http.delete(`${imagesPath}/:imageId`, () => HttpResponse.json({ code: 'INTERNAL', message: 'Boom' }, { status: 500 })))
    const { result } = await setup('r-twin')
    await act(async () => {
      await result.current.remove(result.current.images[1]!)
    })
    expect(result.current.errors).toEqual(['That photo couldn’t be removed. Try again.'])
    expect(result.current.busy).toBe(false)
  })

  it('moves a photo to the front as the cover, or to another position', async () => {
    const { result, onChanged } = await setup('r-deluxe')
    const third = result.current.images[2]!
    await act(async () => {
      await result.current.move(third, 0)
    })
    expect(result.current.note).toBe('This photo is the cover now. Guests see it first.')
    expect(onChanged.mock.calls[0]![0][0].id).toBe(third.id)

    const fresh = await setup('r-family')
    await act(async () => {
      await fresh.result.current.move(fresh.result.current.images[0]!, 2)
    })
    expect(fresh.result.current.note).toBe('Photo moved to position 3.')
  })

  it('reloads when the photos changed elsewhere, and reports other failures', async () => {
    const stale = await setup('r-deluxe', (room) => ({ ...room, version: room.version - 1 }))
    await act(async () => {
      await stale.result.current.move(stale.result.current.images[1]!, 0)
    })
    expect(stale.onConflict).toHaveBeenCalledTimes(1)
    expect(stale.result.current.errors).toEqual(['The photos changed since you opened this room. They’ve been reloaded; try again.'])

    mockServer.use(http.put(`${imagesPath}/order`, () => HttpResponse.json({ code: 'INTERNAL', message: 'Boom' }, { status: 500 })))
    const broken = await setup('r-family')
    await act(async () => {
      await broken.result.current.move(broken.result.current.images[1]!, 0)
    })
    expect(broken.onConflict).not.toHaveBeenCalled()
    expect(broken.result.current.errors).toEqual(['The photo couldn’t be moved. Try again.'])
  })
})
