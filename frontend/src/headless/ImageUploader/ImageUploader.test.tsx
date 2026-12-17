import { fireEvent, render, screen, within } from '@testing-library/react'
import userEvent from '@testing-library/user-event'

import { makeFile } from '@/test/fixtures/rooms'

import { ImageUploader } from './ImageUploader'
import type { ImageUploaderProps } from './types'
import { describeTypes, formatMegabytes, moveImage, validateFiles } from './useImageUploader'

const MB = 1024 * 1024
const images = [
  { id: 'a', src: 'https://cdn.test/a.jpg', alt: 'Room, photo 1' },
  { id: 'b', src: 'https://cdn.test/b.jpg', alt: 'Room, photo 2' },
  { id: 'c', src: 'https://cdn.test/c.jpg', alt: 'Room, photo 3' },
]

function setup(props: Partial<ImageUploaderProps> = {}) {
  const handlers = { onUpload: vi.fn(), onRemove: vi.fn(), onReorder: vi.fn() }
  render(
    <ImageUploader label="Photos" images={images} maxImages={10} maxBytes={5 * MB} acceptedTypes={['image/jpeg', 'image/png']} {...handlers} {...props} />,
  )
  return handlers
}

describe('validateFiles', () => {
  const rules = { remaining: 2, maxImages: 10, maxBytes: 5 * MB, acceptedTypes: ['image/jpeg', 'image/png'] }

  it('accepts valid files up to the remaining count', () => {
    const result = validateFiles([makeFile('a.jpg'), makeFile('b.png', 'image/png'), makeFile('c.jpg')], rules)
    expect(result.accepted.map((f) => f.name)).toEqual(['a.jpg', 'b.png'])
    expect(result.rejected).toEqual([{ name: 'c.jpg', reason: 'c.jpg wasn’t added. A room can have 10 photos.' }])
  })

  it('rejects wrong types, oversized and empty files with a reason', () => {
    const result = validateFiles([makeFile('a.gif', 'image/gif'), makeFile('big.jpg', 'image/jpeg', 5 * MB + 1), makeFile('empty.jpg', 'image/jpeg', 0)], rules)
    expect(result.accepted).toEqual([])
    expect(result.rejected).toEqual([
      { name: 'a.gif', reason: 'a.gif isn’t a JPEG or PNG.' },
      { name: 'big.jpg', reason: 'big.jpg is over 5 MB.' },
      { name: 'empty.jpg', reason: 'empty.jpg is empty.' },
    ])
  })

  it('accepts a file of exactly the size limit', () => {
    expect(validateFiles([makeFile('edge.jpg', 'image/jpeg', 5 * MB)], rules).accepted).toHaveLength(1)
  })
})

describe('helpers', () => {
  it('moves an ID and refuses moves off either end', () => {
    expect(moveImage(['a', 'b', 'c'], 'c', -1)).toEqual(['a', 'c', 'b'])
    expect(moveImage(['a', 'b'], 'a', -1)).toBeNull()
    expect(moveImage(['a', 'b'], 'b', 1)).toBeNull()
    expect(moveImage(['a'], 'zzz', 1)).toBeNull()
  })

  it('describes limits in words', () => {
    expect(describeTypes(['image/jpeg', 'image/png', 'image/webp'])).toBe('JPEG, PNG or WEBP')
    expect(describeTypes(['image/png'])).toBe('PNG')
    expect(formatMegabytes(1.5 * MB)).toBe('1.5 MB')
  })
})

describe('ImageUploader', () => {
  it('shows the photos in order with the first marked as cover, the rules and the count', () => {
    setup()
    const region = screen.getByRole('region', { name: 'Photos' })
    expect(within(region).getByRole('heading', { level: 3, name: 'Photos' })).toBeInTheDocument()
    const tiles = within(region).getAllByRole('img')
    expect(tiles.map((img) => img.getAttribute('alt'))).toEqual(['Room, photo 1', 'Room, photo 2', 'Room, photo 3'])
    expect(screen.getByText('Cover')).toBeInTheDocument()
    expect(screen.getByText(/JPEG or PNG, up to 5 MB each/)).toHaveTextContent('JPEG or PNG, up to 5 MB each. 3 of 10')
  })

  it('renders the heading at the level asked for', () => {
    setup({ headingLevel: 2 })
    expect(screen.getByRole('heading', { level: 2, name: 'Photos' })).toBeInTheDocument()
  })

  it('uploads picked files that pass the checks and lists the rejected ones', async () => {
    const user = userEvent.setup({ applyAccept: false })
    const { onUpload } = setup()
    const good = makeFile('good.jpg')

    await user.upload(screen.getByLabelText('Choose photos to upload'), [good, makeFile('doc.pdf', 'application/pdf'), makeFile('huge.png', 'image/png', 6 * MB)])

    expect(onUpload).toHaveBeenCalledWith([good])
    const alerts = screen.getAllByRole('alert')
    expect(alerts.map((line) => line.textContent)).toEqual(['doc.pdf isn’t a JPEG or PNG.', 'huge.png is over 5 MB.'])

    await user.click(screen.getByRole('button', { name: 'Dismiss' }))
    expect(screen.queryByRole('alert')).not.toBeInTheDocument()
  })

  it('accepts files dropped on the drop zone', () => {
    const { onUpload } = setup()
    const dropzone = screen.getByTestId('image-dropzone')
    const file = makeFile('dropped.png', 'image/png')

    fireEvent.dragEnter(dropzone)
    fireEvent.drop(dropzone, { dataTransfer: { files: [file] } })

    expect(onUpload).toHaveBeenCalledWith([file])
  })

  it('moves, makes cover and removes photos with labelled buttons', async () => {
    const user = userEvent.setup()
    const { onReorder, onRemove } = setup()

    // Only the moves that make sense are offered.
    expect(screen.queryByRole('button', { name: 'Move photo 1 earlier' })).not.toBeInTheDocument()
    expect(screen.queryByRole('button', { name: 'Make photo 1 the cover' })).not.toBeInTheDocument()
    expect(screen.queryByRole('button', { name: 'Move photo 3 later' })).not.toBeInTheDocument()

    await user.click(screen.getByRole('button', { name: 'Move photo 2 earlier' }))
    expect(onReorder).toHaveBeenLastCalledWith(['b', 'a', 'c'])

    await user.click(screen.getByRole('button', { name: 'Move photo 2 later' }))
    expect(onReorder).toHaveBeenLastCalledWith(['a', 'c', 'b'])

    await user.click(screen.getByRole('button', { name: 'Make photo 3 the cover' }))
    expect(onReorder).toHaveBeenLastCalledWith(['c', 'a', 'b'])

    await user.click(screen.getByRole('button', { name: 'Remove photo 1' }))
    expect(onRemove).toHaveBeenCalledWith('a')
  })

  it('shows uploads in progress and blocks new files meanwhile', () => {
    setup({ pending: ['new.jpg'] })
    expect(screen.getByText('Uploading new.jpg…')).toBeInTheDocument()
    expect(screen.getByRole('button', { name: /add more/i })).toBeDisabled()
    expect(screen.getByRole('region', { name: 'Photos' })).toHaveAttribute('aria-busy', 'true')
    expect(screen.getByText('4 of 10')).toBeInTheDocument()
  })

  it('marks a photo with a change in flight as busy', () => {
    setup({ busyIds: ['a'] })
    expect(screen.getByRole('button', { name: 'Remove photo 1' })).toBeDisabled()
    expect(screen.queryByRole('button', { name: 'Move photo 1 later' })).not.toBeInTheDocument()
  })

  it('offers "Add photos" when the gallery is empty', () => {
    setup({ images: [] })
    expect(screen.getByRole('button', { name: /add photos/i })).toBeEnabled()
    expect(screen.getByText('0 of 10')).toBeInTheDocument()
  })

  it('hides the drop zone when the gallery is full', () => {
    setup({ maxImages: 3 })
    expect(screen.queryByTestId('image-dropzone')).not.toBeInTheDocument()
    expect(screen.getByText('That’s the most photos a room can have. Remove one to add another.')).toBeInTheDocument()
  })

  it('is read-only when disabled, with the reason', () => {
    setup({ images: [], disabled: true, disabledReason: 'Publish the room first.' })
    expect(screen.getByText('No photos yet.')).toBeInTheDocument()
    expect(screen.getByText('Publish the room first.')).toBeInTheDocument()
    expect(screen.queryByRole('button')).not.toBeInTheDocument()
  })

  it('accepts a custom tile template', () => {
    setup({ renderImage: (image, state) => <span>{`${image.id}${state.isCover ? ' (cover)' : ''}`}</span> })
    expect(screen.getByText('a (cover)')).toBeInTheDocument()
    expect(screen.getByText('b')).toBeInTheDocument()
  })
})
