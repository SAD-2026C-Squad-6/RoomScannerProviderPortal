import { render, screen } from '@testing-library/react'
import userEvent from '@testing-library/user-event'

import { apiError, deferred, ROOM_ID } from '@/test/fixtures/rooms'

import { getRoomAvailability, type RoomAvailability } from '../services'
import { AvailabilityCalendar } from './AvailabilityCalendar'

vi.mock('../services', async (importActual) => ({ ...(await importActual<typeof import('../services')>()), getRoomAvailability: vi.fn() }))

const april: RoomAvailability = {
  from: '2027-04-01',
  to: '2027-05-01',
  nights: {
    '2027-04-12': { available: 3, total: 4 },
    '2027-04-13': { available: 1, total: 4 },
    '2027-04-14': { available: 0, total: 4 },
  },
}

beforeEach(() => {
  vi.clearAllMocks()
  // Only Date is faked, so user-event's timers keep working.
  vi.useFakeTimers({ toFake: ['Date'] })
  vi.setSystemTime(new Date(2027, 3, 12, 9, 0))
})

afterEach(() => vi.useRealTimers())

describe('AvailabilityCalendar', () => {
  it('shows rooms left per night for the current month', async () => {
    vi.mocked(getRoomAvailability).mockResolvedValue(april)
    render(<AvailabilityCalendar roomId={ROOM_ID} roomName="Deluxe" />)

    expect(screen.getByRole('status')).toHaveTextContent('Loading availability…')
    expect(screen.getByRole('table', { name: 'Availability of Deluxe, April 2027' })).toHaveAttribute('aria-busy', 'true')

    expect(await screen.findByRole('button', { name: 'Monday 12 April 2027: 3 of 4 rooms left' })).toHaveTextContent('3 left')
    expect(screen.getByRole('button', { name: 'Tuesday 13 April 2027: 1 of 4 rooms left' })).toHaveClass('bg-[#FCF0D4]')
    expect(screen.getByRole('button', { name: 'Wednesday 14 April 2027: 0 of 4 rooms left' })).toHaveClass('bg-[#FBE7E7]')
    expect(screen.getByRole('button', { name: 'Thursday 15 April 2027: no availability data' })).toBeEnabled()
    expect(screen.getByRole('button', { name: 'Sunday 11 April 2027: past' })).toBeDisabled()
    expect(getRoomAvailability).toHaveBeenCalledWith(ROOM_ID, '2027-04-01', '2027-05-01', expect.any(AbortSignal))
  })

  it('shows a night’s details when selected', async () => {
    const user = userEvent.setup()
    vi.mocked(getRoomAvailability).mockResolvedValue(april)
    render(<AvailabilityCalendar roomId={ROOM_ID} roomName="Deluxe" />)

    await user.click(await screen.findByRole('button', { name: /14 April 2027/ }))
    expect(screen.getByRole('status')).toHaveTextContent('Wednesday 14 April 2027: 0 of 4 rooms left. Sold out.')
  })

  it('loads the next month and cannot go back before this month', async () => {
    const user = userEvent.setup()
    const may = deferred<RoomAvailability>()
    vi.mocked(getRoomAvailability).mockResolvedValueOnce(april).mockReturnValueOnce(may.promise)
    render(<AvailabilityCalendar roomId={ROOM_ID} roomName="Deluxe" />)

    expect(screen.getByRole('button', { name: 'Previous month' })).toBeDisabled()
    await user.click(screen.getByRole('button', { name: 'Next month' }))

    expect(screen.getByRole('heading', { name: 'May 2027' })).toBeInTheDocument()
    expect(getRoomAvailability).toHaveBeenLastCalledWith(ROOM_ID, '2027-05-01', '2027-06-01', expect.any(AbortSignal))
    may.resolve({ from: '2027-05-01', to: '2027-06-01', nights: { '2027-05-03': { available: 2, total: 4 } } })
    expect(await screen.findByRole('button', { name: 'Monday 3 May 2027: 2 of 4 rooms left' })).toBeInTheDocument()
  })

  it('explains that availability is not offered yet, without an error retry', async () => {
    vi.mocked(getRoomAvailability).mockRejectedValue(apiError('NOT_FOUND', 404))
    render(<AvailabilityCalendar roomId={ROOM_ID} roomName="Deluxe" />)
    expect(await screen.findByText(/Nightly availability is not available yet/)).toBeInTheDocument()
    expect(screen.queryByRole('alert')).not.toBeInTheDocument()
  })

  it('shows an outage with a retry that reloads', async () => {
    const user = userEvent.setup()
    vi.mocked(getRoomAvailability).mockRejectedValueOnce(apiError('SERVICE_UNAVAILABLE', 503)).mockResolvedValueOnce(april)
    render(<AvailabilityCalendar roomId={ROOM_ID} roomName="Deluxe" />)

    expect(await screen.findByRole('alert')).toHaveTextContent('The service didn’t answer. Try again in a minute.')
    await user.click(screen.getByRole('button', { name: 'Try again' }))
    expect(await screen.findByRole('button', { name: /12 April 2027: 3 of 4/ })).toBeInTheDocument()
    expect(screen.queryByRole('alert')).not.toBeInTheDocument()
  })
})
