import { render, screen, waitFor, within } from '@testing-library/react'
import userEvent from '@testing-library/user-event'
import { MemoryRouter, Route, Routes, useLocation } from 'react-router-dom'

import { authorizeMockApi, setupMockApi } from '@/test/mockApi'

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

const resultNames = async () =>
  within(await screen.findByRole('region', { name: 'Search results' }))
    .getAllByRole('heading', { level: 3 })
    .map((heading) => heading.textContent)

describe('SearchPage', () => {
  it('shows provider summaries with rating, services, room types, free units and price (PP-SEARCH-S02)', async () => {
    renderPage('/search?q=sunrise')
    expect(await resultNames()).toEqual(['Sunrise Homestay'])
    const results = screen.getByRole('region', { name: 'Search results' })
    expect(results).toHaveTextContent('Homestay')
    expect(results).toHaveTextContent('4.6(128 ratings)')
    expect(results).toHaveTextContent('Free Wi-Fi, Kitchen, Washing machine, Pets allowed')
    expect(within(results).getByRole('list', { name: 'Rooms at Sunrise Homestay' })).toHaveTextContent('Double bed2 free · $155.56 a night')
  })

  it('loads more results on demand (PP-SEARCH-M02)', async () => {
    renderPage()
    expect(await resultNames()).toHaveLength(20)
    await userEvent.click(screen.getByRole('button', { name: 'Show more' }))
    await waitFor(async () => expect(await resultNames()).toHaveLength(23))
    expect(screen.queryByRole('button', { name: 'Show more' })).not.toBeInTheDocument()
  })

  it('matches any of the amenities picked, and keeps the filters in the URL (PP-SEARCH-M01)', async () => {
    renderPage('/search?city=VN-DL')
    await screen.findByRole('region', { name: 'Search results' })
    await userEvent.click(screen.getByRole('button', { name: 'Pets allowed' }))
    await userEvent.click(screen.getByRole('button', { name: 'Search' }))
    await waitFor(async () => expect(await resultNames()).toEqual(['Sunrise Homestay', 'Đà Lạt Garden Resort']))
    expect(screen.getByLabelText('url')).toHaveTextContent('city=VN-DL&amenity=PETS_ALLOWED')
    // The form isn't rebuilt by its own search: focus stays on the button, and the count is read out.
    expect(screen.getByRole('button', { name: 'Search' })).toHaveFocus()
    expect(screen.getByText('2 places match.')).toHaveAttribute('role', 'status')
  })

  it('still shows results when ratings couldn’t be read', async () => {
    renderPage('/search?q=bang')
    expect(await screen.findByRole('region', { name: 'Search results' })).toHaveTextContent('Ratings unavailable right now')
  })

  it('asks guests to check availability when stock isn’t known', async () => {
    renderPage('/search?q=cloud')
    expect(await screen.findByText('Ask about availability')).toBeInTheDocument()
  })

  it('checks the dates before searching', async () => {
    renderPage()
    await screen.findByRole('region', { name: 'Search results' })
    await userEvent.type(screen.getByLabelText('Check-in'), '2027-04-15')
    await userEvent.type(screen.getByLabelText('Check-out'), '2027-04-12')
    await userEvent.click(screen.getByRole('button', { name: 'Search' }))
    expect(screen.getByLabelText('Check-out')).toHaveAccessibleDescription('Check-out must be after check-in.')
    expect(screen.getByLabelText('url')).toHaveTextContent('')
  })

  it('explains when nothing matches, and clears the filters', async () => {
    renderPage('/search?q=zzzz')
    expect(await screen.findByText('No places match')).toBeInTheDocument()
    await userEvent.click(screen.getByRole('button', { name: 'Clear filters' }))
    expect(await resultNames()).toHaveLength(20)
    expect(screen.getByLabelText('Keyword')).toHaveValue('')
  })
})
