import { endpoints, requestPolicies } from '@/config/endpoints'
import { http } from '@/shared/http'
import { apiError, makeFile, ROOM_ID } from '@/test/fixtures/rooms'

import { deleteRoomImage, reorderRoomImages, uploadRoomImage } from './roomImageService'

vi.mock('@/shared/http', async (importActual) => ({
  ...(await importActual<typeof import('@/shared/http')>()),
  http: { get: vi.fn(), post: vi.fn(), put: vi.fn(), patch: vi.fn(), delete: vi.fn(), request: vi.fn() },
}))

const imagesDto = (version: number | null = 5) => ({
  roomId: ROOM_ID,
  images: [
    { imageId: 'b', thumbnailUrl: 'https://cdn.test/b-t.jpg', fullUrl: 'https://cdn.test/b.jpg', position: 1 },
    { imageId: 'a', thumbnailUrl: 'https://cdn.test/a-t.jpg', fullUrl: 'https://cdn.test/a.jpg', position: 0 },
  ],
  version,
})

beforeEach(() => vi.clearAllMocks())

describe('uploadRoomImage', () => {
  it('posts the file as multipart field `file` with the upload policy', async () => {
    vi.mocked(http.post).mockResolvedValue(imagesDto())
    const file = makeFile('room.jpg')

    const result = await uploadRoomImage(ROOM_ID, file)

    const [path, body, options] = vi.mocked(http.post).mock.calls[0] ?? []
    expect(path).toBe(endpoints.catalogue.roomImages(ROOM_ID))
    expect(body).toBeInstanceOf(FormData)
    expect((body as FormData).get('file')).toBeInstanceOf(File)
    expect(options).toEqual(requestPolicies.imageUpload)
    expect(result.version).toBe(5)
    expect(result.images.map((image) => image.id)).toEqual(['a', 'b'])
  })

  it('rejects with the server code when the room is full', async () => {
    vi.mocked(http.post).mockRejectedValue(apiError('IMAGE_LIMIT_REACHED', 409))
    await expect(uploadRoomImage(ROOM_ID, makeFile('x.png', 'image/png'))).rejects.toMatchObject({ code: 'IMAGE_LIMIT_REACHED' })
  })
})

describe('deleteRoomImage', () => {
  it('deletes one image and returns the rest', async () => {
    vi.mocked(http.delete).mockResolvedValue({ ...imagesDto(6), images: [] })
    const result = await deleteRoomImage(ROOM_ID, 'a')
    expect(http.delete).toHaveBeenCalledWith(endpoints.catalogue.roomImage(ROOM_ID, 'a'))
    expect(result).toEqual({ images: [], version: 6 })
  })

  it('keeps a null version (archived room)', async () => {
    vi.mocked(http.delete).mockResolvedValue({ roomId: ROOM_ID, images: null, version: null })
    expect(await deleteRoomImage(ROOM_ID, 'a')).toEqual({ images: [], version: null })
  })
})

describe('reorderRoomImages', () => {
  it('PUTs every image ID once, in order, with the version', async () => {
    vi.mocked(http.put).mockResolvedValue(imagesDto(7))
    await reorderRoomImages(ROOM_ID, ['b', 'a'], 6)
    expect(http.put).toHaveBeenCalledWith(endpoints.catalogue.roomImageOrder(ROOM_ID), { imageIds: ['b', 'a'], version: 6 })
  })

  it('rejects with VERSION_CONFLICT on a stale version', async () => {
    vi.mocked(http.put).mockRejectedValue(apiError('VERSION_CONFLICT', 409))
    await expect(reorderRoomImages(ROOM_ID, ['a'], 1)).rejects.toMatchObject({ code: 'VERSION_CONFLICT' })
  })
})
