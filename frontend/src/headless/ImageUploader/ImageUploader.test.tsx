import { render, screen, within } from '@testing-library/react'
import userEvent from '@testing-library/user-event'

import { checkImages, ImageUploader, type ImageUploaderProps, type UploaderImage } from '.'

const limits = { accept: ['image/jpeg', 'image/png'], maxBytes: 5 * 1024 * 1024, maxCount: 4 }
const MB = 1024 * 1024

function file(name: string, type = 'image/jpeg', size = MB) {
  const result = new File(['x'], name, { type })
  Object.defineProperty(result, 'size', { value: size })
  return result
}

const images: UploaderImage[] = [
  { id: 'a', url: '/images/a', alt: 'Bed' },
  { id: 'b', url: '/images/b', alt: 'Balcony' },
]

function renderUploader(props: Partial<ImageUploaderProps> = {}) {
  const handlers = { onAdd: vi.fn(), onRemove: vi.fn(), onMove: vi.fn() }
  render(<ImageUploader images={images} limits={limits} subject="Lake View" {...handlers} {...props} />)
  return handlers
}

describe('checkImages', () => {
  it('refuses wrong types, big files and files past the limit, in order', () => {
    const { accepted, rejected } = checkImages(
      [file('ok.jpg'), file('pool.webp', 'image/webp'), file('lobby.jpg', 'image/jpeg', 7 * MB), file('two.png', 'image/png'), file('three.jpg')],
      limits,
      2,
    )
    expect(accepted.map((entry) => entry.name)).toEqual(['ok.jpg', 'two.png'])
    expect(rejected.map((entry) => entry.message)).toEqual([
      'pool.webp isn’t a JPEG or PNG.',
      'lobby.jpg is over 5 MB.',
      'three.jpg wasn’t added. A room can have 4 photos.',
    ])
  })
})

describe('ImageUploader', () => {
  it('shows the count, the cover and each photo', () => {
    renderUploader()
    expect(screen.getByText('2 of 4')).toBeInTheDocument()
    const tiles = within(screen.getByRole('list', { name: 'Photos of Lake View' })).getAllByRole('listitem')
    expect(within(tiles[0]!).getByText('Cover')).toBeInTheDocument()
    expect(within(tiles[0]!).getByRole('img', { name: 'Bed' })).toBeInTheDocument()
  })

  it('uploads accepted files and lists refused ones', async () => {
    const { onAdd } = renderUploader()
    await userEvent.upload(screen.getByLabelText('Add photos to Lake View'), [file('room.png', 'image/png'), file('huge.jpg', 'image/jpeg', 6 * MB)], {
      applyAccept: false,
    })
    expect(onAdd).toHaveBeenCalledWith([expect.objectContaining({ name: 'room.png' })])
    expect(screen.getByRole('alert')).toHaveTextContent('huge.jpg is over 5 MB.')
  })

  it('removes, reorders and sets the cover', async () => {
    const { onRemove, onMove } = renderUploader()
    await userEvent.click(screen.getByRole('button', { name: 'Remove photo 1 of Lake View' }))
    expect(onRemove).toHaveBeenCalledWith(images[0])
    await userEvent.click(screen.getByRole('button', { name: 'Make photo 2 of Lake View the cover' }))
    expect(onMove).toHaveBeenLastCalledWith(images[1], 0)
    await userEvent.click(screen.getByRole('button', { name: 'Move photo 1 of Lake View later' }))
    expect(onMove).toHaveBeenLastCalledWith(images[0], 1)
    expect(screen.queryByRole('button', { name: 'Move photo 1 of Lake View earlier' })).not.toBeInTheDocument()
  })

  it('offers the moves in a menu for small screens', async () => {
    const { onMove } = renderUploader()
    await userEvent.click(screen.getByRole('button', { name: 'Move photo 2 of Lake View' }))
    await userEvent.click(screen.getByRole('menuitem', { name: 'Earlier' }))
    expect(onMove).toHaveBeenCalledWith(images[1], 0)
  })

  it('hides the add tile at the limit and every action when read-only', () => {
    const full = [...images, { id: 'c', url: '/c', alt: 'c' }, { id: 'd', url: '/d', alt: 'd' }]
    const { unmount } = render(<ImageUploader images={full} limits={limits} onAdd={vi.fn()} onRemove={vi.fn()} onMove={vi.fn()} />)
    expect(screen.queryByLabelText(/Add photos/)).not.toBeInTheDocument()
    unmount()
    renderUploader({ editable: false })
    expect(screen.queryByRole('button')).not.toBeInTheDocument()
    expect(screen.queryByLabelText(/Add photos/)).not.toBeInTheDocument()
  })

  it('shows uploads in progress, server errors and the last change', () => {
    renderUploader({
      images: [...images, { id: 'up', url: 'blob:x', alt: 'New photo', status: 'uploading' }],
      note: '1 photo added. 3 of 4 used.',
      errors: ['balcony.jpg wasn’t added. A room can have 4 photos.'],
      busy: true,
    })
    expect(screen.getByRole('img', { name: 'Uploading' })).toBeInTheDocument()
    expect(screen.getByRole('status')).toHaveTextContent('1 photo added.')
    expect(screen.getByRole('alert')).toHaveTextContent('balcony.jpg')
    // Marked unavailable but still focusable, so keyboard focus isn't dropped while a change saves.
    const remove = screen.getByRole('button', { name: 'Remove photo 1 of Lake View' })
    expect(remove).toHaveAttribute('aria-disabled', 'true')
    expect(remove).toBeEnabled()
  })
})
