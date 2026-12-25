import { act, renderHook } from '@testing-library/react'

import { apiError, deferred, makeFile, makeRoom, ROOM_ID } from '@/test/fixtures/rooms'

import { deleteRoomImage, reorderRoomImages, uploadRoomImage, type Room, type RoomImages } from '../services'
import { useRoomImages } from './useRoomImages'

vi.mock('../services', async (importActual) => ({
  ...(await importActual<typeof import('../services')>()),
  uploadRoomImage: vi.fn(),
  deleteRoomImage: vi.fn(),
  reorderRoomImages: vi.fn(),
}))

const image = (id: string, position: number) => ({ id, thumbnailUrl: `t-${id}`, fullUrl: `f-${id}`, position })
const answer = (version: number | null, ...ids: string[]): RoomImages => ({ images: ids.map((id, i) => image(id, i)), version })

beforeEach(() => vi.clearAllMocks())

function setup(room: Room = makeRoom()) {
  const onChange = vi.fn()
  const hook = renderHook(({ current }) => useRoomImages(current, onChange), { initialProps: { current: room } })
  return { ...hook, onChange }
}

describe('useRoomImages', () => {
  it('maps images for the gallery with cover-aware alt text', () => {
    const { result } = setup()
    expect(result.current.images).toEqual([
      { id: 'img-1', src: 'https://cdn.test/t1.jpg', fullSrc: 'https://cdn.test/f1.jpg', alt: 'Deluxe Sea View, photo 1 (cover)' },
      { id: 'img-2', src: 'https://cdn.test/t2.jpg', fullSrc: 'https://cdn.test/f2.jpg', alt: 'Deluxe Sea View, photo 2' },
    ])
    expect(result.current.maxImages).toBe(10)
    expect(result.current.canEdit).toBe(true)
  })

  it('uploads files one at a time and passes each answer on', async () => {
    vi.mocked(uploadRoomImage).mockResolvedValueOnce(answer(4, 'img-1', 'img-2', 'n1')).mockResolvedValueOnce(answer(5, 'img-1', 'img-2', 'n1', 'n2'))
    const { result, onChange } = setup()
    const files = [makeFile('a.jpg'), makeFile('b.jpg')]

    await act(() => result.current.upload(files))

    expect(uploadRoomImage).toHaveBeenNthCalledWith(1, ROOM_ID, files[0])
    expect(uploadRoomImage).toHaveBeenNthCalledWith(2, ROOM_ID, files[1])
    expect(onChange).toHaveBeenLastCalledWith({ images: expect.any(Array), version: 5 })
    expect(result.current.uploadQueue).toEqual([])
    expect(result.current.errors).toEqual([])
  })

  it('shows the files still uploading', async () => {
    const first = deferred<RoomImages>()
    vi.mocked(uploadRoomImage).mockReturnValueOnce(first.promise).mockResolvedValueOnce(answer(5, 'x'))
    const { result } = setup()

    let done: Promise<void> = Promise.resolve()
    act(() => {
      done = result.current.upload([makeFile('a.jpg'), makeFile('b.jpg')])
    })
    expect(result.current.uploadQueue).toEqual(['a.jpg', 'b.jpg'])
    expect(result.current.isBusy).toBe(true)

    await act(async () => {
      first.resolve(answer(4, 'x'))
      await done
    })
    expect(result.current.uploadQueue).toEqual([])
  })

  it('names the file that failed and continues with the rest', async () => {
    vi.mocked(uploadRoomImage).mockRejectedValueOnce(apiError('UNSUPPORTED_MEDIA_TYPE', 415)).mockResolvedValueOnce(answer(4, 'ok'))
    const { result, onChange } = setup()

    await act(() => result.current.upload([makeFile('bad.jpg'), makeFile('good.jpg')]))

    expect(result.current.errors).toEqual(['bad.jpg isn’t a JPEG or PNG.'])
    expect(onChange).toHaveBeenCalledTimes(1)
  })

  it('stops once the room is full and drops the files that are left', async () => {
    vi.mocked(uploadRoomImage).mockRejectedValue(apiError('IMAGE_LIMIT_REACHED', 409))
    const { result } = setup()

    await act(() => result.current.upload([makeFile('a.jpg'), makeFile('b.jpg'), makeFile('c.jpg')]))

    expect(uploadRoomImage).toHaveBeenCalledTimes(1)
    expect(result.current.uploadQueue).toEqual([])
    expect(result.current.errors).toEqual(['a.jpg wasn’t added. A room can have 10 photos.'])
  })

  it('ignores an empty file list', async () => {
    const { result } = setup()
    await act(() => result.current.upload([]))
    expect(uploadRoomImage).not.toHaveBeenCalled()
  })

  it('removes an image, marking it busy meanwhile', async () => {
    const pending = deferred<RoomImages>()
    vi.mocked(deleteRoomImage).mockReturnValue(pending.promise)
    const { result, onChange } = setup()

    let done: Promise<void> = Promise.resolve()
    act(() => {
      done = result.current.remove('img-2')
    })
    expect(result.current.busyIds).toEqual(['img-2'])

    await act(async () => {
      pending.resolve(answer(4, 'img-1'))
      await done
    })
    expect(deleteRoomImage).toHaveBeenCalledWith(ROOM_ID, 'img-2')
    expect(onChange).toHaveBeenCalledWith({ images: [image('img-1', 0)], version: 4 })
    expect(result.current.busyIds).toEqual([])
  })

  it('does not pass a null version on (archived room)', async () => {
    vi.mocked(deleteRoomImage).mockResolvedValue(answer(null))
    const { result, onChange } = setup()
    await act(() => result.current.remove('img-1'))
    expect(onChange).toHaveBeenCalledWith({ images: [] })
  })

  it('reorders with the latest version, also right after an upload', async () => {
    vi.mocked(uploadRoomImage).mockResolvedValue(answer(4, 'img-1', 'img-2', 'n'))
    vi.mocked(reorderRoomImages).mockResolvedValue(answer(5, 'n', 'img-1', 'img-2'))
    const { result } = setup()

    await act(() => result.current.upload([makeFile('n.jpg')]))
    await act(() => result.current.reorder(['n', 'img-1', 'img-2']))

    expect(reorderRoomImages).toHaveBeenCalledWith(ROOM_ID, ['n', 'img-1', 'img-2'], 4)
  })

  it('flags a version conflict on reorder and clears errors on demand', async () => {
    vi.mocked(reorderRoomImages).mockRejectedValue(apiError('VERSION_CONFLICT', 409))
    const { result } = setup()

    await act(() => result.current.reorder(['img-2', 'img-1']))
    expect(result.current.isConflict).toBe(true)
    expect(result.current.errors[0]).toMatch(/Someone saved this room while you were editing/)

    act(() => result.current.clearErrors())
    expect(result.current.errors).toEqual([])
    expect(result.current.isConflict).toBe(false)
  })

  it('is read-only for a draft room', () => {
    const { result } = setup(makeRoom({ status: 'DRAFT' }))
    expect(result.current.canEdit).toBe(false)
  })
})
