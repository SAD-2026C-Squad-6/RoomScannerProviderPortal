import { act, render, screen, waitFor, within } from '@testing-library/react'
import userEvent from '@testing-library/user-event'
import { MemoryRouter, Route, Routes } from 'react-router-dom'

import { db, mockTiming } from '@/mocks'
import { invalidateQueries } from '@/shared/hooks'
import { authorizeMockApi, http, HttpResponse, mockServer, setupMockApi } from '@/test/mockApi'

import RoomDetailsPage from './RoomDetailsPage'

setupMockApi()
const settleMs = mockTiming.settleMs
beforeEach(() => {
  authorizeMockApi()
  mockTiming.settleMs = 20
})
afterEach(() => {
  mockTiming.settleMs = settleMs
})

function renderPage(roomId = 'r-deluxe') {
  render(
    <MemoryRouter initialEntries={[`/rooms/${roomId}`]}>
      <Routes>
        <Route path="/rooms/:roomId" element={<RoomDetailsPage />} />
      </Routes>
    </MemoryRouter>,
  )
}

const mockRoom = (roomId: string) => db.rooms.find((room) => room.roomId === roomId)!

function captureRequests(match: (request: Request) => boolean) {
  const bodies: unknown[] = []
  mockServer.events.on('request:start', async ({ request }) => {
    if (match(request)) bodies.push(await request.clone().json())
  })
  return bodies
}

afterEach(() => mockServer.events.removeAllListeners())

describe('RoomDetailsPage', () => {
  it('shows the room, its photos and what guests pay (PP-ROOM-S03)', async () => {
    mockRoom('r-deluxe').packageId = null
    renderPage()
    expect(await screen.findByRole('heading', { level: 1, name: 'Deluxe Double' })).toBeInTheDocument()
    expect(await screen.findByText('Sunrise Da Lat, double bed, sleeps 3 guests')).toBeInTheDocument()
    expect(screen.getByText('On sale')).toBeInTheDocument()
    const price = screen.getByRole('region', { name: 'What guests pay a night' })
    expect(price).toHaveTextContent('$155.56')
    expect(price).toHaveTextContent('6 units of this room.')
    expect(price).toHaveTextContent('No discount on this room.')
    expect(within(screen.getByRole('list', { name: 'Photos of Deluxe Double' })).getAllByRole('img')).toHaveLength(4)
  })

  it('lists the room’s bookings, latest stay first, each linking to the booking', async () => {
    renderPage('r-family')
    const history = await screen.findByRole('list', { name: 'Bookings for this room' })
    const entries = within(history).getAllByRole('listitem')
    expect(entries.map((entry) => within(entry).getByRole('link').textContent)).toEqual(['Marco Rossi', 'Quang Vu', 'Hoa Pham'])
    expect(within(history).getByRole('link', { name: 'Marco Rossi' })).toHaveAttribute('href', '/bookings/BK-10479')
    expect(entries[2]).toHaveTextContent('Completed')
  })

  it('changes the room’s Premium discount package from its page (PP-DISCOUNT-S01)', async () => {
    renderPage()
    const card = await screen.findByRole('region', { name: 'Discount for Premium members' })
    const picker = await within(card).findByRole('button', { name: /Discount package/ })
    await waitFor(() => expect(picker).toBeEnabled()) // once the packages are loaded
    await userEvent.click(picker)
    await userEvent.click(screen.getByRole('option', { name: /Long Stay −15%/ }))
    // A save, then the room and policies read again: allow for a busy test run.
    expect(await within(card).findByText('Deluxe Double is on Long Stay −15% for Premium members.', {}, { timeout: 3000 })).toBeInTheDocument()
    await waitFor(() => expect(screen.getByRole('region', { name: 'What guests pay a night' })).toHaveTextContent('$132.23'), { timeout: 3000 })
    expect(mockRoom('r-deluxe').packageId).toBe('p-longstay')
  })

  it('shows the full price first, then what Premium members pay (PP-DISCOUNT-S01)', async () => {
    renderPage()
    const price = await screen.findByRole('region', { name: 'What guests pay a night' })
    expect(price).toHaveTextContent('$155.56Premium members pay $140 with Winter Saver.')
  })

  it('asks for a missing price again, and leaves the details being edited alone', async () => {
    const sellable = mockRoom('r-deluxe').sellable
    mockRoom('r-deluxe').sellable = null
    renderPage()
    const price = await screen.findByRole('region', { name: 'What guests pay a night' })
    expect(price).toHaveTextContent('The price and units can’t be shown right now. The room is still on sale.')
    await userEvent.type(await screen.findByLabelText('Room name'), ' Plus')

    await userEvent.click(within(price).getByRole('button', { name: 'Try again' }))
    expect(await within(price).findByText('The price and units still can’t be shown. Try again in a few minutes.')).toBeInTheDocument()

    mockRoom('r-deluxe').sellable = sellable
    await userEvent.click(within(price).getByRole('button', { name: 'Try again' }))
    expect(await within(price).findByText('$155.56')).toBeInTheDocument()
    expect(within(price).queryByRole('button')).not.toBeInTheDocument()
    expect(screen.getByLabelText('Room name')).toHaveValue('Deluxe Double Plus')
  })

  it.each([
    ['being set up', { status: 'DRAFT' }, 'The price and units show here once the room is on sale.'],
    ['refused', { status: 'DRAFT', statusReason: 'The price must be in USD.' }, 'There is no price to show, because this room isn’t on sale.'],
    ['being archived', { status: 'ARCHIVE_PENDING' }, 'There is no price to show, because this room is being archived.'],
  ] as const)('says why a room %s has no price', async (_state, changes, text) => {
    Object.assign(mockRoom('r-deluxe'), changes)
    renderPage()
    const price = await screen.findByRole('region', { name: 'What guests pay a night' })
    expect(price).toHaveTextContent(text)
    expect(within(price).queryByRole('button')).not.toBeInTheDocument()
  })

  it('saves only what changed, with the version (PP-ROOM-S03, M01)', async () => {
    const patches = captureRequests((request) => request.method === 'PATCH')
    renderPage()
    const name = await screen.findByLabelText('Room name')
    await userEvent.clear(name)
    await userEvent.type(name, 'Deluxe Lake Double')
    await userEvent.click(screen.getByRole('button', { name: 'Washing machine' }))
    await userEvent.click(screen.getByRole('button', { name: 'Save changes' }))
    expect(await screen.findByText('Saved. Guests see the new details now.')).toBeInTheDocument()
    expect(screen.getByRole('heading', { level: 1 })).toHaveTextContent('Deluxe Lake Double')
    expect(patches).toEqual([{ version: 1, name: 'Deluxe Lake Double', amenities: ['FREE_WIFI', 'KITCHEN', 'WASHING_MACHINE'] }])
  })

  it('says when nothing has changed, and discards edits', async () => {
    renderPage()
    await userEvent.click(await screen.findByRole('button', { name: 'Save changes' }))
    expect(await screen.findByText('Nothing has changed yet.')).toBeInTheDocument()
    await userEvent.clear(screen.getByLabelText('Guests it sleeps'))
    await userEvent.type(screen.getByLabelText('Guests it sleeps'), '4')
    await userEvent.click(screen.getByRole('button', { name: 'Discard changes' }))
    expect(screen.getByLabelText('Guests it sleeps')).toHaveValue(3)
  })

  it('never overwrites a newer save: reload, then edit again', async () => {
    renderPage()
    const name = await screen.findByLabelText('Room name')
    const room = mockRoom('r-deluxe')
    room.name = 'Renamed Elsewhere'
    room.version = 5
    await userEvent.clear(name)
    await userEvent.type(name, 'My Name')
    await userEvent.click(screen.getByRole('button', { name: 'Save changes' }))
    expect(await screen.findByText('Someone saved this room while you were editing.')).toBeInTheDocument()
    await userEvent.click(screen.getByRole('button', { name: 'Load latest version' }))
    await waitFor(() => expect(screen.getByLabelText('Room name')).toHaveValue('Renamed Elsewhere'))
    expect(screen.queryByText('Someone saved this room while you were editing.')).not.toBeInTheDocument()
  })

  it.each([
    ['being set up', { status: 'DRAFT' }, 'We’re still setting up this room. Wait a moment while it’s being processed, then you can change its details.', 'Photos can be changed once the room is on sale.'],
    ['refused', { status: 'DRAFT', statusReason: 'The price must be in USD.' }, 'This room isn’t on sale, so its details can’t be changed. Add it again as a new room.', 'This room isn’t on sale, so its photos can’t be changed.'],
    ['being archived', { status: 'ARCHIVE_PENDING' }, 'This room is being archived and can no longer change.', 'This room is being archived, so its photos can’t be changed.'],
  ] as const)('locks a room %s, and says why', async (_state, changes, text, photosText) => {
    Object.assign(mockRoom('r-deluxe'), changes)
    renderPage()
    expect(await screen.findByText(text)).toBeInTheDocument()
    expect(screen.getByText(photosText)).toBeInTheDocument()
    expect(screen.getByLabelText('Room name')).toBeDisabled()
    expect(screen.getByRole('button', { name: 'Save changes' })).toBeDisabled()
    expect(screen.queryByRole('button', { name: 'Archive room' })).not.toBeInTheDocument()
  })

  it('unlocks the details once the room is on sale', async () => {
    mockRoom('r-deluxe').status = 'DRAFT'
    renderPage()
    expect(await screen.findByLabelText('Room name')).toBeDisabled()
    mockRoom('r-deluxe').status = 'ACTIVE'
    act(() => invalidateQueries(['catalogue', 'rooms']))
    await waitFor(() => expect(screen.getByLabelText('Room name')).toBeEnabled())
  })

  it('makes a photo the cover and keeps the version in step for the next save (PP-ROOM-S05)', async () => {
    const orders = captureRequests((request) => request.method === 'PUT')
    const patches = captureRequests((request) => request.method === 'PATCH')
    renderPage()
    await userEvent.click(await screen.findByRole('button', { name: 'Make photo 3 of Deluxe Double the cover' }))
    expect(await screen.findByText('This photo is the cover now. Guests see it first.')).toBeInTheDocument()
    expect(orders).toEqual([{ imageIds: ['img-r-deluxe-3', 'img-r-deluxe-1', 'img-r-deluxe-2', 'img-r-deluxe-4'], version: 1 }])
    await userEvent.clear(screen.getByLabelText('Guests it sleeps'))
    await userEvent.type(screen.getByLabelText('Guests it sleeps'), '4')
    await userEvent.click(screen.getByRole('button', { name: 'Save changes' }))
    expect(await screen.findByText('Saved. Guests see the new details now.')).toBeInTheDocument()
    expect(patches).toEqual([{ version: 2, capacity: 4 }])
  })

  it('removes a photo and says how many are left', async () => {
    renderPage()
    await userEvent.click(await screen.findByRole('button', { name: 'Remove photo 1 of Deluxe Double' }))
    expect(await screen.findByText('Photo removed. 3 of 10 left. The next photo is the cover now.')).toBeInTheDocument()
  })

  it('names photos the Catalogue refuses', async () => {
    URL.createObjectURL = vi.fn(() => 'blob:preview')
    URL.revokeObjectURL = vi.fn()
    mockServer.use(http.post('/api/v1/catalogue/rooms/:roomId/images', () => HttpResponse.json({ code: 'IMAGE_LIMIT_REACHED', message: 'Full' }, { status: 409 })))
    renderPage()
    await userEvent.upload(await screen.findByLabelText('Add photos to Deluxe Double'), new File(['x'], 'pool.jpg', { type: 'image/jpeg' }))
    expect(await screen.findByText('pool.jpg wasn’t added. A room can have 10 photos.')).toBeInTheDocument()
  })

  it('archives the room from its page (PP-ROOM-S04)', async () => {
    renderPage('r-attic')
    await userEvent.click(await screen.findByRole('button', { name: 'Archive room' }))
    await userEvent.click(within(screen.getByRole('group', { name: 'Archive Attic Single?' })).getByRole('button', { name: 'Archive room' }))
    expect(await screen.findByRole('heading', { name: 'Attic Single is archived' }, { timeout: 4000 })).toBeInTheDocument()
    expect(screen.getByRole('link', { name: 'Archived rooms' })).toHaveAttribute('href', '/rooms/archived')
  })

  it('explains a room that isn’t in the catalogue', async () => {
    renderPage('r-nope')
    expect(await screen.findByRole('link', { name: 'All rooms' })).toHaveAttribute('href', '/rooms')
  })

  it('says the same for a cut-off link, which the Catalogue answers with a 400', async () => {
    mockServer.use(
      http.get('/api/v1/catalogue/rooms/:roomId', () =>
        HttpResponse.json({ code: 'INVALID_REQUEST', message: 'The value of ‘roomId’ has the wrong format.', details: [{ field: 'roomId', issue: 'The value has the wrong format' }] }, { status: 400 }),
      ),
    )
    renderPage('4ebc68d9')
    expect(await screen.findByRole('heading', { name: 'This room isn’t in your catalogue' })).toBeInTheDocument()
  })
})
