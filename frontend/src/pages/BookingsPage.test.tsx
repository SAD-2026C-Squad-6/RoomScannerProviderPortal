import { render, screen, waitFor, within } from '@testing-library/react'
import userEvent from '@testing-library/user-event'
import { MemoryRouter, Route, Routes, useLocation } from 'react-router-dom'

import { endpoints } from '@/config/endpoints'
import { db, route } from '@/mocks'
import { authorizeMockApi, http, HttpResponse, mockServer, setupMockApi } from '@/test/mockApi'

import BookingsPage from './BookingsPage'

setupMockApi()
beforeEach(authorizeMockApi)

function Where() {
  const { pathname, search } = useLocation()
  return <output aria-label="where">{decodeURIComponent(pathname + search)}</output>
}

function renderPage(entry = '/bookings') {
  render(
    <MemoryRouter initialEntries={[entry]}>
      <Routes>
        {['/bookings', '/bookings/:bookingRef'].map((path) => (
          <Route
            key={path}
            path={path}
            element={
              <>
                <BookingsPage />
                <Where />
              </>
            }
          />
        ))}
      </Routes>
    </MemoryRouter>,
  )
}

const mockBooking = (ref: string) => db.bookings.find((booking) => booking.bookingRef === ref)!

async function rows(label = 'Waiting bookings') {
  const list = await screen.findByRole('list', { name: label })
  return within(list).getAllByRole('listitem')
}
const guestNames = async (label?: string) => (await rows(label)).map((row) => within(row).getAllByRole('link')[0]!.textContent)

describe('BookingsPage', () => {
  it('opens on Waiting, newest request first, with a count on each list (PP-ROOM-M02)', async () => {
    renderPage()
    expect(await guestNames()).toEqual(['Linh Tran', 'Marco Rossi', 'Aiko Sato', 'David Kim'])
    expect(await screen.findByRole('tab', { name: 'Waiting 4', selected: true })).toBeInTheDocument()
    expect(screen.getByRole('tab', { name: 'Upcoming 3' })).toBeInTheDocument()
    expect(screen.getByRole('tab', { name: 'Archived 2' })).toBeInTheDocument()
    const [, marco, aiko, david] = await rows()
    expect(marco).toHaveTextContent('BK-10479, Family Suite ×2, Sunrise Da Lat')
    expect(aiko).toHaveTextContent('Checks in tomorrow')
    expect(david).toHaveTextContent('Checks in today')
  })

  it('approves from the list: the row leaves Waiting and the guest is told (PP-MONEY-S01)', async () => {
    renderPage()
    await userEvent.click(await screen.findByRole('button', { name: 'Approve Linh Tran' }))
    expect(await screen.findByText('Approved Linh Tran. They get a confirmation email.')).toBeInTheDocument()
    await waitFor(async () => expect(await guestNames()).toEqual(['Marco Rossi', 'Aiko Sato', 'David Kim']))
    expect(await screen.findByRole('tab', { name: 'Waiting 3' })).toBeInTheDocument()
    expect(mockBooking('BK-10482').status).toBe('CONFIRMED')
  })

  it('keeps keyboard focus on the answer when the row leaves the list', async () => {
    renderPage()
    ;(await screen.findByRole('button', { name: 'Approve Linh Tran' })).focus()
    await userEvent.keyboard('{Enter}')
    const note = await screen.findByText('Approved Linh Tran. They get a confirmation email.')
    await waitFor(async () => expect(await guestNames()).not.toContain('Linh Tran'))
    expect(note.parentElement).toHaveFocus()
  })

  it('says an approval is still being confirmed instead of claiming it went through', async () => {
    mockServer.use(
      http.post(route(endpoints.booking.approve, 'bookingRef'), () => HttpResponse.json({ ...mockBooking('BK-10482') }, { status: 200 }), { once: true }),
    )
    renderPage()
    await userEvent.click(await screen.findByRole('button', { name: 'Approve Linh Tran' }))
    expect(await screen.findByText('Approval sent for Linh Tran. It’s still being confirmed; the booking updates once it is.')).toBeInTheDocument()
  })

  it('reports a failed answer on another row while a booking is open', async () => {
    mockServer.use(http.post(route(endpoints.booking.approve, 'bookingRef'), () => HttpResponse.json({ code: 'INTERNAL', message: 'Boom.' }, { status: 500 }), { once: true }))
    renderPage('/bookings/BK-10479')
    await screen.findByRole('heading', { name: 'Marco Rossi' })
    await userEvent.click(await screen.findByRole('button', { name: 'Approve Linh Tran' }))
    expect(await screen.findByRole('alert')).toHaveTextContent(/.+/)
  })

  it('shows a booking in full: price, Premium discount and the held payment', async () => {
    renderPage('/bookings/BK-10482')
    const panel = await screen.findByRole('complementary', { name: 'Linh Tran' })
    expect(panel).toHaveTextContent('BK-10482, requested')
    expect(panel).toHaveTextContent('2 adults, 1 child')
    expect(within(panel).getByLabelText('Price')).toHaveTextContent('3 nights × $155.56$466.68')
    expect(panel).toHaveTextContent('Winter Saver −10%, Premium member−$46.67')
    expect(panel).toHaveTextContent('Total$420.01')
    expect(panel).toHaveTextContent('The guest’s payment is held until you answer.')
    expect(panel).toHaveTextContent('This request stays open until you approve or decline it.')
  })

  it('declines only after asking, with an optional reason for the guest', async () => {
    renderPage()
    await userEvent.click(await screen.findByRole('button', { name: 'Decline Marco Rossi' }))
    expect(screen.getByLabelText('where')).toHaveTextContent('/bookings/BK-10479')
    const question = await screen.findByRole('group', { name: 'Decline Marco Rossi’s request?' })
    await userEvent.click(within(question).getByRole('button', { name: 'Keep it' }))
    expect(mockBooking('BK-10479').status).toBe('PENDING_APPROVAL')

    await userEvent.click(screen.getByRole('button', { name: 'Decline' }))
    await userEvent.type(screen.getByLabelText('Reason for the guest (optional)'), 'Both suites are closed for repairs.')
    await userEvent.click(screen.getByRole('button', { name: 'Decline request' }))
    expect(await screen.findByText('Declined Marco Rossi’s request. They’ve been told by email and their refund has started.')).toBeInTheDocument()
    const panel = await screen.findByRole('complementary', { name: 'Marco Rossi' })
    await waitFor(() => expect(panel).toHaveTextContent('You cancelled this booking. Reason sent: “Both suites are closed for repairs.”'))
    expect(mockBooking('BK-10479')).toMatchObject({ status: 'CANCELLED', cancelledBy: 'PROVIDER', cancelReason: 'Both suites are closed for repairs.' })
  })

  it('cancels a confirmed stay before it starts', async () => {
    renderPage('/bookings/BK-10466?view=upcoming')
    await userEvent.click(await screen.findByRole('button', { name: 'Cancel booking' }))
    await userEvent.click(within(screen.getByRole('group', { name: 'Cancel Emma Wilson’s booking?' })).getByRole('button', { name: 'Cancel booking' }))
    expect(await screen.findByText('Cancelled Emma Wilson’s booking. They’ve been told by email and their refund has started.')).toBeInTheDocument()
    expect(mockBooking('BK-10466').status).toBe('CANCELLED')
  })

  it('archives a finished booking with Undo, and lists it under Archived', async () => {
    renderPage('/bookings/BK-10458?view=past')
    expect(await guestNames('Past bookings')).toEqual(['Nguyen Minh', 'Hoa Pham'])
    await userEvent.click(await screen.findByRole('button', { name: 'Archive' }))
    expect(await screen.findByText('Archived Nguyen Minh’s booking (BK-10458).')).toBeInTheDocument()
    await waitFor(async () => expect(await guestNames('Past bookings')).toEqual(['Hoa Pham']))
    expect(mockBooking('BK-10458').status).toBe('COMPLETED')

    await userEvent.click(screen.getByRole('button', { name: 'Undo' }))
    expect(await screen.findByText('Nguyen Minh’s booking (BK-10458) is back in the lists.')).toBeInTheDocument()
    await waitFor(async () => expect(await guestNames('Past bookings')).toEqual(['Nguyen Minh', 'Hoa Pham']))
  })

  it('switches lists from the tabs, keeping them in the URL', async () => {
    renderPage()
    await userEvent.click(await screen.findByRole('tab', { name: /Archived/ }))
    expect(await guestNames('Archived bookings')).toEqual(['Ana Garcia', 'Peter Novak'])
    expect(screen.getByLabelText('where')).toHaveTextContent('/bookings?view=archived')
  })

  it('finds a guest or booking number, and offers to show everything when nothing matches', async () => {
    renderPage()
    await userEvent.type(await screen.findByRole('searchbox', { name: 'Search bookings' }), 'aiko{Enter}')
    await waitFor(async () => expect(await guestNames()).toEqual(['Aiko Sato']))
    expect(screen.getByLabelText('where')).toHaveTextContent('/bookings?q=aiko')

    await userEvent.clear(screen.getByRole('searchbox', { name: 'Search bookings' }))
    await userEvent.type(screen.getByRole('searchbox', { name: 'Search bookings' }), 'nobody{Enter}')
    expect(await screen.findByText('No bookings match this search and filter.')).toBeInTheDocument()
    await userEvent.click(screen.getByRole('button', { name: 'Show all bookings' }))
    await waitFor(async () => expect(await guestNames()).toHaveLength(4))
  })

  it('explains when the guest cancelled before the answer arrived', async () => {
    renderPage()
    await screen.findByRole('button', { name: 'Approve Aiko Sato' })
    Object.assign(mockBooking('BK-10475'), { status: 'CANCELLED', cancelledBy: 'CUSTOMER' })
    await userEvent.click(screen.getByRole('button', { name: 'Approve Aiko Sato' }))
    expect(await screen.findByRole('alert')).toHaveTextContent('Aiko Sato cancelled this booking before your answer reached us.')
    await waitFor(async () => expect(await guestNames()).not.toContain('Aiko Sato'))
  })

  it('says when the list can’t load, and tries again', async () => {
    mockServer.use(http.get(endpoints.booking.bookings, () => HttpResponse.json({ code: 'SERVICE_UNAVAILABLE', message: 'Down.' }, { status: 503 }), { once: true }))
    mockServer.use(http.get(endpoints.booking.bookings, () => HttpResponse.json({ code: 'SERVICE_UNAVAILABLE', message: 'Down.' }, { status: 503 }), { once: true }))
    mockServer.use(http.get(endpoints.booking.bookings, () => HttpResponse.json({ code: 'SERVICE_UNAVAILABLE', message: 'Down.' }, { status: 503 }), { once: true }))
    renderPage()
    await userEvent.click(await screen.findByRole('button', { name: 'Try again' }, { timeout: 8000 }))
    expect(await guestNames()).toHaveLength(4)
  }, 15000)

  it('says when a booking isn’t found', async () => {
    mockServer.use(http.get(route(endpoints.booking.booking, 'ref'), () => HttpResponse.json({ code: 'NOT_FOUND', message: 'No.' }, { status: 404 })))
    renderPage('/bookings/BK-00000')
    expect(await screen.findByRole('heading', { level: 2, name: /isn’t/ })).toBeInTheDocument()
  })
})
