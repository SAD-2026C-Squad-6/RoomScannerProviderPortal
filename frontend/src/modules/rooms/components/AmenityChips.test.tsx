import { render, screen } from '@testing-library/react'
import userEvent from '@testing-library/user-event'

import { apiError, deferred, makeRoom } from '@/test/fixtures/rooms'

import { getRoomReferenceData, updateRoomAmenities, type Room } from '../services'
import { AmenityChips } from './AmenityChips'

vi.mock('../services', async (importActual) => ({
  ...(await importActual<typeof import('../services')>()),
  getRoomReferenceData: vi.fn(),
  updateRoomAmenities: vi.fn(),
}))

const reference = {
  roomTypes: [],
  amenities: [
    { code: 'FREE_WIFI', label: 'Free Wi-Fi' },
    { code: 'KITCHEN', label: 'Kitchen' },
  ],
}

beforeEach(() => {
  vi.clearAllMocks()
  vi.mocked(getRoomReferenceData).mockResolvedValue(reference)
})

function setup(room: Room = makeRoom()) {
  const onSaved = vi.fn()
  const onReload = vi.fn()
  const view = render(<AmenityChips room={room} onSaved={onSaved} onReload={onReload} />)
  return { ...view, onSaved, onReload }
}

describe('AmenityChips', () => {
  it('shows the fixed amenities as chips with the room’s set selected', async () => {
    setup()
    expect(screen.getByLabelText('Loading amenities')).toBeInTheDocument()
    expect(await screen.findByRole('button', { name: 'Free Wi-Fi' })).toHaveAttribute('aria-pressed', 'true')
    expect(screen.getByRole('button', { name: 'Kitchen' })).toHaveAttribute('aria-pressed', 'false')
    expect(screen.getByRole('button', { name: 'Save amenities' })).toBeDisabled()
  })

  it('adds an amenity and saves it', async () => {
    const user = userEvent.setup()
    const saved = makeRoom({ amenities: ['FREE_WIFI', 'KITCHEN'], version: 4 })
    const pending = deferred<Room>()
    vi.mocked(updateRoomAmenities).mockReturnValue(pending.promise)
    const { onSaved, rerender, onReload } = setup()

    await user.click(await screen.findByRole('button', { name: 'Kitchen' }))
    await user.click(screen.getByRole('button', { name: 'Save amenities' }))

    expect(screen.getByRole('button', { name: 'Saving…' })).toBeDisabled()
    expect(updateRoomAmenities).toHaveBeenCalledWith(saved.id, ['FREE_WIFI', 'KITCHEN'], 3)

    pending.resolve(saved)
    await vi.waitFor(() => expect(onSaved).toHaveBeenCalledWith(saved))
    rerender(<AmenityChips room={saved} onSaved={onSaved} onReload={onReload} />)
    expect(screen.getByRole('status')).toHaveTextContent('Amenities saved.')
  })

  it('removes an amenity and discards the change', async () => {
    const user = userEvent.setup()
    setup()
    await user.click(await screen.findByRole('button', { name: 'Free Wi-Fi' }))
    expect(screen.getByRole('button', { name: 'Free Wi-Fi' })).toHaveAttribute('aria-pressed', 'false')

    await user.click(screen.getByRole('button', { name: 'Discard changes' }))
    expect(screen.getByRole('button', { name: 'Free Wi-Fi' })).toHaveAttribute('aria-pressed', 'true')
    expect(screen.queryByRole('button', { name: 'Discard changes' })).not.toBeInTheDocument()
  })

  it('offers a reload after a version conflict', async () => {
    const user = userEvent.setup()
    vi.mocked(updateRoomAmenities).mockRejectedValue(apiError('VERSION_CONFLICT', 409))
    const { onReload } = setup()

    await user.click(await screen.findByRole('button', { name: 'Kitchen' }))
    await user.click(screen.getByRole('button', { name: 'Save amenities' }))

    expect(await screen.findByRole('alert')).toHaveTextContent('Someone saved this room while you were editing. Your changes aren’t saved.')
    await user.click(screen.getByRole('button', { name: 'Load latest version' }))
    expect(onReload).toHaveBeenCalled()
  })

  it('shows a failed save with a retry that saves again', async () => {
    const user = userEvent.setup()
    vi.mocked(updateRoomAmenities).mockRejectedValueOnce(apiError('SERVICE_UNAVAILABLE', 503)).mockResolvedValueOnce(makeRoom({ amenities: ['FREE_WIFI', 'KITCHEN'], version: 4 }))
    setup()

    await user.click(await screen.findByRole('button', { name: 'Kitchen' }))
    await user.click(screen.getByRole('button', { name: 'Save amenities' }))

    expect(await screen.findByRole('alert')).toHaveTextContent('The service didn’t answer. Try again in a minute.')
    await user.click(screen.getByRole('button', { name: 'Try again' }))
    expect(updateRoomAmenities).toHaveBeenCalledTimes(2)
  })

  it('is read-only while the room is not active', async () => {
    setup(makeRoom({ status: 'DRAFT' }))
    expect(await screen.findByRole('button', { name: 'Kitchen' })).toBeDisabled()
    expect(screen.getByText('Amenities can be changed once the room is active.')).toBeInTheDocument()
    expect(screen.queryByRole('button', { name: 'Save amenities' })).not.toBeInTheDocument()
  })

  it('shows an error with a retry when the amenity list fails to load', async () => {
    const user = userEvent.setup()
    vi.mocked(getRoomReferenceData).mockRejectedValueOnce(apiError('SERVICE_UNAVAILABLE', 503))
    setup()

    expect(await screen.findByRole('alert')).toHaveTextContent('The service didn’t answer. Try again in a minute.')
    await user.click(screen.getByRole('button', { name: 'Try again' }))
    expect(await screen.findByRole('button', { name: 'Kitchen' })).toBeInTheDocument()
  })

  it('says so when no amenities are offered', async () => {
    vi.mocked(getRoomReferenceData).mockResolvedValue({ roomTypes: [], amenities: [] })
    setup()
    expect(await screen.findByText('No amenities are offered yet.')).toBeInTheDocument()
  })
})
