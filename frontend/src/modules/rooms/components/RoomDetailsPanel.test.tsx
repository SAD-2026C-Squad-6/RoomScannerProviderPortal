import { fireEvent, render, screen, within } from '@testing-library/react'
import userEvent from '@testing-library/user-event'

import { apiError, makeRoom, ROOM_ID } from '@/test/fixtures/rooms'

import { getRoom, getRoomAvailability, getRoomReferenceData, updateRoomAmenities } from '../services'
import { RoomDetailsPanel } from './RoomDetailsPanel'

vi.mock('../services', async (importActual) => ({
  ...(await importActual<typeof import('../services')>()),
  getRoom: vi.fn(),
  getRoomReferenceData: vi.fn(),
  getRoomAvailability: vi.fn(),
  updateRoomAmenities: vi.fn(),
}))

beforeEach(() => {
  vi.clearAllMocks()
  vi.mocked(getRoomReferenceData).mockResolvedValue({ roomTypes: [], amenities: [{ code: 'FREE_WIFI', label: 'Free Wi-Fi' }, { code: 'KITCHEN', label: 'Kitchen' }] })
  vi.mocked(getRoomAvailability).mockResolvedValue({ from: '', to: '', nights: {} })
})

const sellable = { pricePerNight: { amount: 5000, currency: 'USD' }, baseQuantity: 4, asOf: null }

function setup(onBack = vi.fn()) {
  render(<RoomDetailsPanel roomId={ROOM_ID} listHref="/rooms" branchNames={{ 'branch-1': 'Sunrise Da Lat' }} onBack={onBack} />)
  return { onBack }
}

describe('RoomDetailsPanel', () => {
  it('shows the room’s page: header, price, quantity, photos, amenities and availability', async () => {
    vi.mocked(getRoom).mockResolvedValue(makeRoom({ sellable, branchId: 'branch-1' }))
    setup()

    expect(screen.getByLabelText('Loading room')).toHaveAttribute('aria-busy', 'true')
    expect(await screen.findByRole('heading', { level: 1, name: 'Deluxe Sea View' })).toBeInTheDocument()
    expect(screen.getByText('Sunrise Da Lat · Double · Sleeps 2')).toBeInTheDocument()
    expect(screen.getByText('Active')).toBeInTheDocument()

    const price = screen.getByRole('region', { name: 'What guests pay a night' })
    expect(within(price).getByTestId('room-price')).toHaveTextContent(/50\.00/)
    expect(within(price).getByText('Rooms of this type').nextElementSibling).toHaveTextContent('4')

    expect(screen.getByRole('heading', { level: 2, name: 'Photos' })).toBeInTheDocument()
    expect(screen.getByRole('heading', { level: 2, name: 'Amenities' })).toBeInTheDocument()
    expect(screen.getByRole('heading', { level: 2, name: 'Availability' })).toBeInTheDocument()
  })

  it('says when price and quantity are unavailable', async () => {
    vi.mocked(getRoom).mockResolvedValue(makeRoom({ sellable: null }))
    setup()
    expect(await screen.findByText(/Price and quantity can’t load right now/)).toBeInTheDocument()
    expect(screen.getAllByText('Not set')).toHaveLength(2)
  })

  it('goes back to the list from "All rooms", leaving modified clicks to the browser', async () => {
    const user = userEvent.setup()
    vi.mocked(getRoom).mockResolvedValue(makeRoom())
    const { onBack } = setup()

    await screen.findByRole('heading', { level: 1, name: 'Deluxe Sea View' })
    const back = screen.getByRole('link', { name: 'All rooms' })
    expect(back).toHaveAttribute('href', '/rooms')
    await user.click(back)
    expect(onBack).toHaveBeenCalledTimes(1)
    fireEvent.click(back, { ctrlKey: true })
    expect(onBack).toHaveBeenCalledTimes(1)
  })

  it('shows "not in your catalogue" for a 404, with a way back', async () => {
    const user = userEvent.setup()
    vi.mocked(getRoom).mockRejectedValue(apiError('NOT_FOUND', 404))
    const { onBack } = setup()

    expect(await screen.findByRole('heading', { level: 1, name: 'This room isn’t in your catalogue' })).toBeInTheDocument()
    expect(screen.getByText('The link may be wrong, or the room belongs to another account.')).toBeInTheDocument()
    await user.click(screen.getByRole('link', { name: 'Back to Rooms' }))
    expect(onBack).toHaveBeenCalled()
  })

  it('shows any other failure with a retry', async () => {
    const user = userEvent.setup()
    vi.mocked(getRoom).mockRejectedValueOnce(apiError('SERVICE_UNAVAILABLE', 503)).mockResolvedValueOnce(makeRoom())
    setup()

    expect(await screen.findByRole('alert')).toHaveTextContent('The service didn’t answer. Try again in a minute.')
    expect(screen.getByRole('link', { name: 'All rooms' })).toBeInTheDocument()
    await user.click(screen.getByRole('button', { name: 'Try again' }))
    expect(await screen.findByRole('heading', { level: 1, name: 'Deluxe Sea View' })).toBeInTheDocument()
  })

  it('keeps a saved change on the page', async () => {
    const user = userEvent.setup()
    vi.mocked(getRoom).mockResolvedValue(makeRoom({ sellable }))
    vi.mocked(updateRoomAmenities).mockResolvedValue(makeRoom({ amenities: ['FREE_WIFI', 'KITCHEN'], version: 4 }))
    setup()

    await user.click(await screen.findByRole('button', { name: 'Kitchen' }))
    await user.click(screen.getByRole('button', { name: 'Save amenities' }))

    expect(await screen.findByText('Amenities saved.')).toBeInTheDocument()
    expect(screen.getByRole('button', { name: 'Kitchen' })).toHaveAttribute('aria-pressed', 'true')
    // The sellable snapshot (not in the amenities reply) is kept.
    expect(screen.getByTestId('room-price')).toHaveTextContent(/50\.00/)
  })
})
