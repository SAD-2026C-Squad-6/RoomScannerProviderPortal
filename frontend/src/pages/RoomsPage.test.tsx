import { render, screen } from '@testing-library/react'
import userEvent from '@testing-library/user-event'
import { MemoryRouter, Route, Routes, useLocation } from 'react-router-dom'

import App from '@/App'
import { getRoom, getRoomAvailability, getRoomReferenceData, listBranches, listRooms } from '@/modules/rooms/services'
import { makeRoom } from '@/test/fixtures/rooms'

vi.mock('@/modules/rooms/services', async (importActual) => ({
  ...(await importActual<typeof import('@/modules/rooms/services')>()),
  listBranches: vi.fn(),
  listRooms: vi.fn(),
  getRoom: vi.fn(),
  getRoomReferenceData: vi.fn(),
  getRoomAvailability: vi.fn(),
}))

function Location() {
  const location = useLocation()
  return <output data-testid="location">{location.pathname + location.search}</output>
}

function renderAt(path: string) {
  return render(
    <MemoryRouter initialEntries={[path]}>
      <App />
      <Routes>
        <Route path="*" element={<Location />} />
      </Routes>
    </MemoryRouter>,
  )
}

beforeEach(() => {
  vi.clearAllMocks()
  vi.mocked(listBranches).mockResolvedValue([{ id: 'b1', name: 'Saigon Central', cityName: 'Ho Chi Minh City', countryCode: 'VN' }])
  vi.mocked(listRooms).mockResolvedValue({ rooms: [makeRoom({ id: 'r1', name: 'Deluxe' })], nextCursor: null })
  vi.mocked(getRoom).mockResolvedValue(makeRoom({ id: 'r1', name: 'Deluxe', sellable: null }))
  vi.mocked(getRoomReferenceData).mockResolvedValue({ roomTypes: [], amenities: [] })
  vi.mocked(getRoomAvailability).mockResolvedValue({ from: '', to: '', nights: {} })
})

describe('RoomsPage', () => {
  it('renders at /rooms', async () => {
    renderAt('/rooms')
    expect(screen.getByRole('heading', { level: 1, name: 'Rooms' })).toBeInTheDocument()
    expect(await screen.findByRole('link', { name: 'Deluxe' })).toHaveAttribute('href', '/rooms/r1')
  })

  it('opens a room in the URL and goes back to the list', async () => {
    const user = userEvent.setup()
    renderAt('/rooms?branch=b1')

    const link = await screen.findByRole('link', { name: 'Deluxe' })
    expect(link).toHaveAttribute('href', '/rooms/r1?branch=b1')
    await user.click(link)
    expect(screen.getByTestId('location')).toHaveTextContent('/rooms/r1?branch=b1')
    expect(await screen.findByRole('heading', { level: 1, name: 'Deluxe' })).toBeInTheDocument()

    const back = screen.getByRole('link', { name: 'All rooms' })
    expect(back).toHaveAttribute('href', '/rooms?branch=b1')
    await user.click(back)
    expect(screen.getByTestId('location')).toHaveTextContent('/rooms?branch=b1')
    expect(await screen.findByRole('heading', { level: 1, name: 'Rooms' })).toBeInTheDocument()
  })

  it('reads the branch filter from the URL and writes changes back', async () => {
    const user = userEvent.setup()
    renderAt('/rooms?branch=b1')
    await screen.findByRole('link', { name: 'Deluxe' })
    expect(listRooms).toHaveBeenCalledWith({ branchId: 'b1' }, expect.any(AbortSignal))

    await user.selectOptions(screen.getByRole('combobox', { name: 'Branch' }), '')
    expect(screen.getByTestId('location')).toHaveTextContent(/^\/rooms$/)
  })

  it('deep-links straight to a room', async () => {
    renderAt('/rooms/r1')
    expect(await screen.findByRole('heading', { level: 1, name: 'Deluxe' })).toBeInTheDocument()
    expect(getRoom).toHaveBeenCalledWith('r1', expect.any(AbortSignal))
  })
})
