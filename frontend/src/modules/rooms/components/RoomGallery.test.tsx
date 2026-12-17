import { render, screen, within } from '@testing-library/react'
import userEvent from '@testing-library/user-event'

import { apiError, deferred, makeFile, makeRoom, ROOM_ID } from '@/test/fixtures/rooms'

import { deleteRoomImage, reorderRoomImages, uploadRoomImage, type Room, type RoomImages } from '../services'
import { RoomGallery } from './RoomGallery'

vi.mock('../services', async (importActual) => ({
  ...(await importActual<typeof import('../services')>()),
  uploadRoomImage: vi.fn(),
  deleteRoomImage: vi.fn(),
  reorderRoomImages: vi.fn(),
}))

const answer = (version: number, ...ids: string[]): RoomImages => ({
  images: ids.map((id, position) => ({ id, thumbnailUrl: `https://cdn.test/${id}.jpg`, fullUrl: `https://cdn.test/${id}-full.jpg`, position })),
  version,
})

beforeEach(() => vi.clearAllMocks())

function setup(room: Room = makeRoom()) {
  const onChange = vi.fn()
  const onReload = vi.fn()
  const view = render(<RoomGallery room={room} onChange={onChange} onReload={onReload} />)
  return { ...view, onChange, onReload }
}

describe('RoomGallery', () => {
  it('shows the room’s photos with the cover first', () => {
    setup()
    const gallery = screen.getByRole('region', { name: 'Photos' })
    expect(within(gallery).getByRole('heading', { level: 2, name: 'Photos' })).toBeInTheDocument()
    expect(within(gallery).getAllByRole('img').map((img) => img.getAttribute('alt'))).toEqual([
      'Deluxe Sea View, photo 1 (cover)',
      'Deluxe Sea View, photo 2',
    ])
    expect(screen.getByText('2 of 10')).toBeInTheDocument()
  })

  it('uploads a picked photo, showing progress, and passes the new images on', async () => {
    const user = userEvent.setup()
    const pending = deferred<RoomImages>()
    vi.mocked(uploadRoomImage).mockReturnValue(pending.promise)
    const { onChange } = setup()
    const file = makeFile('balcony.jpg')

    await user.upload(screen.getByLabelText('Choose photos to upload'), file)

    expect(uploadRoomImage).toHaveBeenCalledWith(ROOM_ID, file)
    expect(screen.getByText('Uploading balcony.jpg…')).toBeInTheDocument()
    pending.resolve(answer(4, 'img-1', 'img-2', 'new'))
    await vi.waitFor(() => expect(onChange).toHaveBeenCalledWith({ images: answer(4, 'img-1', 'img-2', 'new').images, version: 4 }))
    expect(screen.queryByText('Uploading balcony.jpg…')).not.toBeInTheDocument()
  })

  it('does not send a file that is too large', async () => {
    const user = userEvent.setup()
    setup()
    await user.upload(screen.getByLabelText('Choose photos to upload'), makeFile('huge.jpg', 'image/jpeg', 6 * 1024 * 1024))
    expect(uploadRoomImage).not.toHaveBeenCalled()
    expect(screen.getByRole('alert')).toHaveTextContent('huge.jpg is over 5 MB.')
  })

  it('makes a photo the cover by moving it first', async () => {
    const user = userEvent.setup()
    vi.mocked(reorderRoomImages).mockResolvedValue(answer(4, 'img-2', 'img-1'))
    const { onChange } = setup()

    await user.click(screen.getByRole('button', { name: 'Make photo 2 the cover' }))

    expect(reorderRoomImages).toHaveBeenCalledWith(ROOM_ID, ['img-2', 'img-1'], 3)
    await vi.waitFor(() => expect(onChange).toHaveBeenCalledWith({ images: answer(4, 'img-2', 'img-1').images, version: 4 }))
  })

  it('removes a photo', async () => {
    const user = userEvent.setup()
    vi.mocked(deleteRoomImage).mockResolvedValue(answer(4, 'img-2'))
    setup()
    await user.click(screen.getByRole('button', { name: 'Remove photo 1' }))
    expect(deleteRoomImage).toHaveBeenCalledWith(ROOM_ID, 'img-1')
  })

  it('gives each refused upload its own line naming the file, and dismisses them', async () => {
    const user = userEvent.setup()
    vi.mocked(uploadRoomImage).mockRejectedValueOnce(apiError('PAYLOAD_TOO_LARGE', 413)).mockRejectedValueOnce(apiError('SERVICE_UNAVAILABLE', 503))
    setup()

    await user.upload(screen.getByLabelText('Choose photos to upload'), [makeFile('a.jpg'), makeFile('garden.jpg')])
    await vi.waitFor(() => expect(screen.getAllByRole('alert')).toHaveLength(2))
    expect(screen.getAllByRole('alert').map((line) => line.textContent)).toEqual([
      'a.jpg is over 5 MB.',
      'garden.jpg wasn’t saved. The photo service didn’t answer. Try again.',
    ])
    expect(screen.queryByRole('button', { name: 'Load latest version' })).not.toBeInTheDocument()

    await user.click(screen.getByRole('button', { name: 'Dismiss' }))
    expect(screen.queryByRole('alert')).not.toBeInTheDocument()
  })

  it('asks to load the latest version after a conflict', async () => {
    const user = userEvent.setup()
    vi.mocked(reorderRoomImages).mockRejectedValue(apiError('VERSION_CONFLICT', 409))
    const { onReload } = setup()

    await user.click(screen.getByRole('button', { name: 'Move photo 2 earlier' }))
    expect(await screen.findByRole('alert')).toHaveTextContent('Someone saved this room while you were editing.')
    await user.click(screen.getByRole('button', { name: 'Load latest version' }))
    expect(onReload).toHaveBeenCalled()
  })

  it('is read-only for a draft, saying why', () => {
    setup(makeRoom({ status: 'DRAFT', images: [] }))
    expect(screen.getByText('Photos can be added once the room is published.')).toBeInTheDocument()
    expect(screen.getByText('No photos yet.')).toBeInTheDocument()
    expect(screen.queryByRole('button', { name: /add photos/i })).not.toBeInTheDocument()
  })
})
