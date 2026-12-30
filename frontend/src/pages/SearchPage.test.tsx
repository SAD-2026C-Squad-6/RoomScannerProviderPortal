import { render, screen, within } from '@testing-library/react'
import userEvent from '@testing-library/user-event'
import { MemoryRouter, Route, Routes, useLocation } from 'react-router-dom'

import { endpoints } from '@/config/endpoints'
import { db } from '@/mocks'
import { http as api } from '@/shared/http'
import { authorizeMockApi, http, HttpResponse, mockServer, setupMockApi } from '@/test/mockApi'

import SearchPage from './SearchPage'

setupMockApi()
beforeEach(authorizeMockApi)

function Url() {
  const { search } = useLocation()
  return <output aria-label="url">{decodeURIComponent(search)}</output>
}

function renderPage(entry = '/search') {
  render(
    <MemoryRouter initialEntries={[entry]}>
      <Routes>
        <Route
          path="/search"
          element={
            <>
              <SearchPage />
              <Url />
            </>
          }
        />
      </Routes>
    </MemoryRouter>,
  )
}

const roomLines = async () => within(await screen.findByRole('list', { name: 'Rooms at Sunrise Homestay' })).getAllByRole('listitem')

/** Enough rooms for a second page. */
function add16Rooms() {
  const [first] = db.rooms
  db.rooms.push(...Array.from({ length: 16 }, (_, index) => ({ ...first!, roomId: `r-more-${index}` })))
}

describe('SearchPage', () => {
  it('shows the host with rating, services, free units and price (PP-SEARCH-S02)', async () => {
    renderPage('/search?q=sunrise')
    expect(await roomLines()).toHaveLength(7)
    const results = screen.getByRole('region', { name: 'Search results' })
    expect(within(results).getByRole('heading', { name: 'Sunrise Homestay' })).toBeInTheDocument()
    expect(results).toHaveTextContent('4.6(128 ratings)')
    expect(results).toHaveTextContent('Free Wi-Fi, Kitchen, Washing machine, Pets allowed')
    expect(results).toHaveTextContent('Deluxe Double, double bed6 free · $155.56 a night')
  })

  it('shows the newest comments, with the rest on the Ratings page (PP-SEARCH-S02)', async () => {
    renderPage()
    const comments = within(await screen.findByRole('list', { name: 'Newest comments' })).getAllByRole('listitem')
    expect(comments).toHaveLength(3)
    expect(comments[0]).toHaveTextContent('4/5 Good location, five minutes from the beach. The air conditioning was loud at night. 18 Dec 2026')
    expect(screen.getByRole('link', { name: 'All ratings and comments' })).toHaveAttribute('href', '/ratings')
  })

  it('adds the next rooms to the same host (PP-SEARCH-M02)', async () => {
    add16Rooms()
    renderPage()
    expect(await roomLines()).toHaveLength(20)
    expect(screen.getByText('20 rooms so far; more load as you scroll.')).toBeInTheDocument()
    await userEvent.click(screen.getByRole('button', { name: 'Show more rooms' }))
    expect(await screen.findByText('23 rooms match.')).toBeInTheDocument()
    expect(await roomLines()).toHaveLength(23)
    expect(screen.getAllByRole('heading', { name: 'Sunrise Homestay' })).toHaveLength(1)
    expect(screen.queryByRole('button', { name: 'Show more rooms' })).not.toBeInTheDocument()
  })

  it('waits as long as the rating can take, and doesn’t ask again by itself', async () => {
    const get = vi.spyOn(api, 'get')
    renderPage()
    await roomLines()
    expect(get).toHaveBeenCalledWith(endpoints.search, expect.objectContaining({ timeoutMs: 20_000, retries: 0 }))
  })

  it('matches any of the amenities picked, and keeps the filters in the URL (PP-SEARCH-M01)', async () => {
    renderPage('/search?city=VN-DL')
    expect(await roomLines()).toHaveLength(4)
    await userEvent.click(screen.getByRole('button', { name: 'Kitchen' }))
    await userEvent.click(screen.getByRole('button', { name: 'Washing machine' }))
    await userEvent.click(screen.getByRole('button', { name: 'Search' }))
    expect(await screen.findByText('2 rooms match.')).toHaveAttribute('role', 'status')
    expect(screen.getByLabelText('url')).toHaveTextContent('city=VN-DL&amenity=KITCHEN&amenity=WASHING_MACHINE')
    // The form isn't rebuilt by its own search: focus stays on the button.
    expect(screen.getByRole('button', { name: 'Search' })).toHaveFocus()
  })

  it('still shows the rooms when the rating couldn’t be read', async () => {
    mockServer.use(
      http.get(endpoints.search, () =>
        HttpResponse.json({
          providers: [
            {
              providerId: 'p1',
              name: 'Sunrise Homestay',
              logoUrl: null,
              type: 'Homestay',
              amenities: [],
              roomTypes: ['DOUBLE'],
              roomSummaries: [{ roomId: 'r1', name: 'Attic', roomType: 'DOUBLE', quantityAvailable: 2, pricePerNight: { amount: 9000, currency: 'USD' } }],
              rating: { status: 'UNAVAILABLE' },
            },
          ],
          nextCursor: null,
        }),
      ),
    )
    renderPage()
    expect(await roomLines()).toHaveLength(1)
    expect(screen.getByRole('region', { name: 'Search results' })).toHaveTextContent('Ratings unavailable right now')
    expect(screen.queryByRole('list', { name: 'Newest comments' })).not.toBeInTheDocument()
  })

  it('asks guests to check availability when stock isn’t known', async () => {
    db.rooms[0]!.sellable = null
    renderPage()
    expect(await screen.findByText('Ask about availability')).toBeInTheDocument()
  })

  it.each([
    ['2027-04-15', '2027-04-12', 'Check-out', 'Check-out must be after check-in.'],
    ['2027-04-15', '2027-05-16', 'Check-out', 'A stay is at most 30 nights.'],
    ['2020-01-01', '2020-01-03', 'Check-in', 'Check-in can’t be in the past.'],
  ])('checks the dates before searching: %s to %s', async (checkIn, checkOut, field, message) => {
    renderPage()
    await roomLines()
    await userEvent.type(screen.getByLabelText('Check-in'), checkIn)
    await userEvent.type(screen.getByLabelText('Check-out'), checkOut)
    await userEvent.click(screen.getByRole('button', { name: 'Search' }))
    expect(screen.getByLabelText(field)).toHaveAccessibleDescription(message)
    expect(screen.getByLabelText('url')).toHaveTextContent('')
  })

  it('explains when nothing matches, and clears the filters', async () => {
    renderPage('/search?q=zzzz')
    expect(await screen.findByText('No rooms match')).toBeInTheDocument()
    await userEvent.click(screen.getByRole('button', { name: 'Clear filters' }))
    expect(await roomLines()).toHaveLength(7)
    expect(screen.getByLabelText('Keyword')).toHaveValue('')
  })

  it('sends a host without a type of place to their profile, because search can’t find them yet', async () => {
    db.profile.providerType = null
    renderPage()
    expect(await screen.findByText('Choose your type of place first')).toBeInTheDocument()
    expect(screen.getByRole('link', { name: 'Go to your profile' })).toHaveAttribute('href', '/profile')
    expect(screen.queryByText('No rooms match')).not.toBeInTheDocument()
  })
})
