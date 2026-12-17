import { render, screen, within } from '@testing-library/react'
import userEvent from '@testing-library/user-event'

import { apiError, makeRoom } from '@/test/fixtures/rooms'

import { getRoom, getRoomAvailability, getRoomReferenceData, listBranches, listRooms } from '../services'
import { RoomManager, type RoomManagerProps } from './RoomManager'

vi.mock('../services', async (importActual) => ({
  ...(await importActual<typeof import('../services')>()),
  listBranches: vi.fn(),
  listRooms: vi.fn(),
  getRoom: vi.fn(),
  getRoomReferenceData: vi.fn(),
  getRoomAvailability: vi.fn(),
}))

const branches = [
  { id: 'b1', name: 'Saigon Central', cityName: 'Ho Chi Minh City', countryCode: 'VN' },
  { id: 'b2', name: 'Hanoi Old Quarter', cityName: 'Hanoi', countryCode: 'VN' },
]
const rooms = [makeRoom({ id: 'r1', name: 'Deluxe', branchId: 'b1' }), makeRoom({ id: 'r2', name: 'Dorm', roomType: 'BUNK' })]

beforeEach(() => {
  vi.clearAllMocks()
  vi.mocked(listBranches).mockResolvedValue(branches)
  vi.mocked(listRooms).mockResolvedValue({ rooms, nextCursor: null })
  vi.mocked(getRoomReferenceData).mockResolvedValue({ roomTypes: [], amenities: [] })
  vi.mocked(getRoomAvailability).mockResolvedValue({ from: '', to: '', nights: {} })
})

function setup(props: Partial<RoomManagerProps> = {}) {
  const handlers = { onBranchChange: vi.fn(), onSelectRoom: vi.fn() }
  const view = render(
    <RoomManager branchId={null} selectedRoomId={null} roomHref={(id) => `/rooms/${id}`} listHref="/rooms" {...handlers} {...props} />,
  )
  return { ...view, ...handlers }
}

describe('RoomManager', () => {
  it('shows the list page: title, branch picker and the rooms with their branch', async () => {
    setup()
    expect(screen.getByRole('heading', { level: 1, name: 'Rooms' })).toBeInTheDocument()
    expect(await screen.findByRole('link', { name: 'Deluxe' })).toHaveAttribute('href', '/rooms/r1')
    expect(screen.getByRole('link', { name: 'Dorm' })).toBeInTheDocument()
    expect(await screen.findByText('Saigon Central, Double · Sleeps 2')).toBeInTheDocument()
  })

  it('filters by branch', async () => {
    const user = userEvent.setup()
    const { onBranchChange } = setup()
    const select = screen.getByRole('combobox', { name: 'Branch' })
    expect(select).toBeDisabled()
    await screen.findByRole('option', { name: 'Hanoi Old Quarter, Hanoi' })

    await user.selectOptions(select, 'b2')
    expect(onBranchChange).toHaveBeenCalledWith('b2')
    await user.selectOptions(select, '')
    expect(onBranchChange).toHaveBeenLastCalledWith(null)
  })

  it('requests the selected branch’s rooms', async () => {
    setup({ branchId: 'b2' })
    await screen.findByRole('link', { name: 'Deluxe' })
    expect(listRooms).toHaveBeenCalledWith({ branchId: 'b2' }, expect.any(AbortSignal))
    expect(screen.getByRole('combobox', { name: 'Branch' })).toHaveValue('b2')
  })

  it('opens a room from its row', async () => {
    const user = userEvent.setup()
    const { onSelectRoom } = setup()
    await user.click(await screen.findByRole('link', { name: 'Dorm' }))
    expect(onSelectRoom).toHaveBeenCalledWith('r2')
  })

  it('shows the room’s own page in place of the list, with a way back', async () => {
    const user = userEvent.setup()
    vi.mocked(getRoom).mockResolvedValue(rooms[0] ?? makeRoom())
    const { onSelectRoom } = setup({ selectedRoomId: 'r1' })

    expect(await screen.findByRole('heading', { level: 1, name: 'Deluxe' })).toBeInTheDocument()
    expect(screen.queryByRole('region', { name: 'Room list' })).not.toBeInTheDocument()
    expect(listRooms).not.toHaveBeenCalled()

    await user.click(screen.getByRole('link', { name: 'All rooms' }))
    expect(onSelectRoom).toHaveBeenCalledWith(null)
  })

  it('explains what to do when there are no branches or rooms yet', async () => {
    vi.mocked(listBranches).mockResolvedValue([])
    vi.mocked(listRooms).mockResolvedValue({ rooms: [], nextCursor: null })
    setup()
    expect(await screen.findByText('No rooms yet. Add a branch first, then add rooms to it.')).toBeInTheDocument()
  })

  it('says when a branch has no rooms', async () => {
    vi.mocked(listRooms).mockResolvedValue({ rooms: [], nextCursor: null })
    setup({ branchId: 'b1' })
    expect(await screen.findByText('This branch has no rooms yet.')).toBeInTheDocument()
  })

  it('still lists rooms when branches fail, with a retry for the branch list', async () => {
    const user = userEvent.setup()
    vi.mocked(listBranches).mockRejectedValueOnce(apiError('SERVICE_UNAVAILABLE', 503)).mockResolvedValueOnce(branches)
    setup()

    const alert = await screen.findByRole('alert')
    expect(alert).toHaveTextContent('The service didn’t answer. Try again in a minute.')
    expect(await screen.findByRole('link', { name: 'Deluxe' })).toBeInTheDocument()
    await user.click(within(alert).getByRole('button', { name: 'Try again' }))
    expect(await screen.findByRole('option', { name: 'Saigon Central, Ho Chi Minh City' })).toBeInTheDocument()
  })

  it('shows a rooms error with a retry', async () => {
    const user = userEvent.setup()
    vi.mocked(listRooms).mockRejectedValueOnce(apiError('NETWORK_ERROR', 0)).mockResolvedValueOnce({ rooms, nextCursor: null })
    setup()
    expect(await screen.findByRole('alert')).toHaveTextContent('Can’t reach RoomScanner.')
    await user.click(screen.getByRole('button', { name: 'Try again' }))
    expect(await screen.findByRole('link', { name: 'Deluxe' })).toBeInTheDocument()
  })
})
