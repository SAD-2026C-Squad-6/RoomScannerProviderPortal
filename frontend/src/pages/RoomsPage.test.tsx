import { render, screen, waitFor, within } from '@testing-library/react'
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

  it('doesn’t offer to add photos to a room that is still being set up, or to archive it', async () => {
    db.rooms.find((room) => room.roomId === 'r-attic')!.status = 'DRAFT'
    renderPage('/rooms?branch=b-dalat')
    expect(await screen.findByText('No photos yet')).toBeInTheDocument()
    expect(screen.queryByRole('link', { name: 'Add photos to Attic Single' })).not.toBeInTheDocument()
    expect(screen.queryByRole('button', { name: 'Archive Attic Single' })).not.toBeInTheDocument()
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

  it('keeps adding a new room’s photos while the host opens another form (PP-ROOM-S05)', async () => {
    URL.createObjectURL = vi.fn(() => 'blob:preview')
    URL.revokeObjectURL = vi.fn()
    renderPage('/rooms?branch=b-hoian')
    await userEvent.click(await screen.findByRole('button', { name: 'Add room' }))
    await userEvent.upload(await screen.findByLabelText(/Add photos/), new File(['x'], 'front.jpg', { type: 'image/jpeg' }))
    await userEvent.type(screen.getByLabelText('Room name'), 'Garden Twin')
    await userEvent.type(screen.getByLabelText('Price a night (USD)'), '40')
    await userEvent.click(screen.getByRole('button', { name: 'Save room' }))
    expect(await screen.findByText(/Garden Twin is saved/)).toBeInTheDocument()
    await userEvent.click(screen.getByRole('button', { name: 'Add branch' }))
    expect(await screen.findByText('Garden Twin is on sale at Sunrise Hoi An with 1 photo.', {}, { timeout: 4000 })).toBeInTheDocument()
    expect(screen.getByLabelText('Branch name')).toBeInTheDocument()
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

  it('archives a room after the host confirms (PP-ROOM-S04)', async () => {
    renderPage('/rooms?branch=b-dalat')
    await userEvent.click(await screen.findByRole('button', { name: 'Archive Attic Single' }))
    const prompt = screen.getByRole('group', { name: 'Archive Attic Single?' })
    expect(prompt).toHaveTextContent('Guests will no longer see it or be able to book it. Bookings already made stay as they are.')
    await userEvent.click(within(prompt).getByRole('button', { name: 'Archive room' }))
    expect(await screen.findByText(/Archiving Attic Single/)).toBeInTheDocument()
    expect(await screen.findByText('Attic Single is archived.', { exact: false }, { timeout: 4000 })).toBeInTheDocument()
    expect(screen.getByRole('link', { name: 'See archived rooms' })).toHaveAttribute('href', '/rooms/archived')
    await waitFor(async () => expect(await roomNames()).not.toContain('Attic Single'))
    await waitFor(() => expect(screen.getByText('Attic Single is archived.', { exact: false })).toHaveFocus())
  })

  it('keeps the room when the host changes their mind', async () => {
    renderPage('/rooms?branch=b-dalat')
    await userEvent.click(await screen.findByRole('button', { name: 'Archive Attic Single' }))
    expect(screen.getByRole('group', { name: 'Archive Attic Single?' })).toHaveFocus()
    await userEvent.click(screen.getByRole('button', { name: 'Keep it' }))
    expect(screen.queryByRole('group', { name: 'Archive Attic Single?' })).not.toBeInTheDocument()
    expect(screen.getByRole('button', { name: 'Archive Attic Single' })).toHaveFocus()

    await userEvent.keyboard('{Enter}')
    await userEvent.keyboard('{Escape}')
    expect(screen.queryByRole('group', { name: 'Archive Attic Single?' })).not.toBeInTheDocument()
    expect(screen.getByRole('button', { name: 'Archive Attic Single' })).toHaveFocus()
  })

  it('says when a room couldn’t be archived', async () => {
    mockServer.use(http.post('/api/v1/catalogue/rooms/:roomId/archive', () => HttpResponse.json({ code: 'SERVICE_UNAVAILABLE', message: 'Down' }, { status: 503 })))
    renderPage('/rooms?branch=b-dalat')
    await userEvent.click(await screen.findByRole('button', { name: 'Archive Attic Single' }))
    await userEvent.click(screen.getByRole('button', { name: 'Archive room' }))
    expect(await screen.findByRole('alert', {}, { timeout: 8000 })).toHaveTextContent('Attic Single couldn’t be archived. It’s still on sale.')
  })

  it('opens the first-branch form for a new provider, with no way to skip it', async () => {
    db.branches.length = 0
    renderPage()
    expect(await screen.findByRole('heading', { name: 'Add your first branch' })).toBeInTheDocument()
    expect(screen.queryByRole('button', { name: 'Close' })).not.toBeInTheDocument()
    expect(screen.queryByRole('button', { name: 'Add room' })).not.toBeInTheDocument()
  })

  it('says when more rooms don’t load, keeps the ones shown, and tries again', async () => {
    let down = true
    mockServer.use(
      http.get('/api/v1/catalogue/rooms', ({ request }) => {
        if (!new URL(request.url).searchParams.has('cursor')) return HttpResponse.json({ items: db.rooms.slice(0, 2), nextCursor: 'next' })
        if (down) return HttpResponse.json({ code: 'SERVICE_UNAVAILABLE', message: 'Down' }, { status: 503 })
        return HttpResponse.json({ items: db.rooms.slice(2, 3), nextCursor: null })
      }),
    )
    renderPage()
    await userEvent.click(await screen.findByRole('button', { name: 'Show more rooms' }))
    expect(await screen.findByRole('alert', {}, { timeout: 8000 })).toHaveTextContent('More rooms couldn’t load.')
    expect(await roomNames()).toHaveLength(2)

    down = false
    await userEvent.click(screen.getByRole('button', { name: 'Try again' }))
    await waitFor(async () => expect(await roomNames()).toHaveLength(3))
    expect(screen.queryByRole('alert')).not.toBeInTheDocument()
  })

  it('offers Try again when branches don’t load', async () => {
    mockServer.use(http.get('/api/v1/catalogue/branches', () => HttpResponse.json({ code: 'SERVICE_UNAVAILABLE', message: 'Down' }, { status: 503 })))
    renderPage()
    // The client retries a GET on 503 before showing the error.
    expect(await screen.findByRole('button', { name: 'Try again' }, { timeout: 8000 })).toBeInTheDocument()
  })
})
