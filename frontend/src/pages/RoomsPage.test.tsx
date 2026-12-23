import { render, screen, within } from '@testing-library/react'
import userEvent from '@testing-library/user-event'
import { MemoryRouter, Route, Routes, useLocation } from 'react-router-dom'

import { db, mockTiming } from '@/mocks'
import { authorizeMockApi, http, HttpResponse, mockServer, setupMockApi } from '@/test/mockApi'

import RoomsPage from './RoomsPage'

setupMockApi()
const settleMs = mockTiming.settleMs
beforeEach(() => {
  authorizeMockApi()
  mockTiming.settleMs = 20
})
afterEach(() => {
  mockTiming.settleMs = settleMs
})

function Url() {
  const { search } = useLocation()
  return <output aria-label="url">{search}</output>
}

function renderPage(entry = '/rooms') {
  render(
    <MemoryRouter initialEntries={[entry]}>
      <Routes>
        <Route
          path="/rooms"
          element={
            <>
              <RoomsPage />
              <Url />
            </>
          }
        />
      </Routes>
    </MemoryRouter>,
  )
}

const roomNames = async () =>
  within(await screen.findByRole('region', { name: 'Room list' }))
    .getAllByRole('heading', { level: 3 })
    .map((heading) => heading.textContent)

describe('RoomsPage', () => {
  it('lists every branch’s rooms with branch, bed, guests and status (PP-ROOM-S03)', async () => {
    renderPage()
    expect(await roomNames()).toEqual(expect.arrayContaining(['Deluxe Double', 'Standard Twin', 'Garden Bungalow']))
    expect(screen.getByText('Sunrise Nha Trang, single/twin bed, sleeps 2 guests')).toBeInTheDocument()
    expect(screen.getAllByText('On sale').length).toBeGreaterThan(0)
  })

  it('shows one branch from the URL, with its address', async () => {
    renderPage('/rooms?branch=b-nhatrang')
    expect(await roomNames()).toEqual(['Standard Twin', 'Backpacker Bunk'])
    expect(screen.getByText(/Nha Trang, Vietnam/)).toBeInTheDocument()
  })

  it('offers to add photos to a room without any', async () => {
    renderPage('/rooms?branch=b-dalat')
    expect(await screen.findByRole('link', { name: 'Add photos to Attic Single' })).toHaveAttribute('href', '/rooms/r-attic')
  })

  it('adds a room, waits for it to go on sale, and marks it New (PP-ROOM-S02)', async () => {
    renderPage('/rooms?branch=b-hoian')
    await userEvent.click(await screen.findByRole('button', { name: 'Add room' }))
    expect(await screen.findByRole('heading', { name: 'Add a room to Sunrise Hoi An' })).toBeInTheDocument()
    await userEvent.type(screen.getByLabelText('Room name'), 'Garden Twin')
    await userEvent.type(screen.getByLabelText('Price a night (USD)'), '40')
    await userEvent.click(screen.getByRole('button', { name: 'Free Wi-Fi' }))
    await userEvent.click(screen.getByRole('button', { name: 'Save room' }))
    expect(await screen.findByText(/Garden Twin is saved/)).toBeInTheDocument()
    expect(await screen.findByText('Garden Twin is on sale at Sunrise Hoi An. Add photos so guests can see it.', {}, { timeout: 4000 })).toBeInTheDocument()
    expect(await roomNames()).toContain('Garden TwinNew')
    expect(screen.queryByRole('button', { name: 'Save room' })).not.toBeInTheDocument()
  })

  it('opens Add room for a branch just added', async () => {
    renderPage()
    await userEvent.click(await screen.findByRole('button', { name: 'Add branch' }))
    await userEvent.type(await screen.findByLabelText('Branch name'), 'Sunrise Hanoi')
    await userEvent.type(screen.getByRole('combobox', { name: 'City' }), 'Han')
    await userEvent.click(await screen.findByRole('option', { name: /Hanoi/ }))
    await userEvent.type(screen.getByLabelText('Street address'), '8 Hang Bac')
    await userEvent.click(screen.getByRole('button', { name: 'Save branch' }))
    expect(await screen.findByText('Sunrise Hanoi is added. Now add the rooms guests can book there.')).toBeInTheDocument()
    expect(await screen.findByRole('heading', { name: 'Add a room to Sunrise Hanoi' })).toBeInTheDocument()
    expect(await screen.findByText('No rooms at Sunrise Hanoi yet')).toBeInTheDocument()
    expect(screen.getByLabelText('url')).toHaveTextContent(/branch=/)
  })

  it('opens the first-branch form for a new provider, with no way to skip it', async () => {
    db.branches.length = 0
    renderPage()
    expect(await screen.findByRole('heading', { name: 'Add your first branch' })).toBeInTheDocument()
    expect(screen.queryByRole('button', { name: 'Close' })).not.toBeInTheDocument()
    expect(screen.queryByRole('button', { name: 'Add room' })).not.toBeInTheDocument()
  })

  it('offers Try again when branches don’t load', async () => {
    mockServer.use(http.get('/api/v1/catalogue/branches', () => HttpResponse.json({ code: 'SERVICE_UNAVAILABLE', message: 'Down' }, { status: 503 })))
    renderPage()
    // The client retries a GET on 503 before showing the error.
    expect(await screen.findByRole('button', { name: 'Try again' }, { timeout: 8000 })).toBeInTheDocument()
  })
})
