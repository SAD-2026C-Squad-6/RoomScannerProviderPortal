import { render, screen, waitFor, within } from '@testing-library/react'
import userEvent from '@testing-library/user-event'
import { createMemoryRouter, RouterProvider } from 'react-router-dom'

import { routes } from '@/app/routes'
import { db } from '@/mocks'
import { AppStateProvider } from '@/state'
import { setupMockApi, signInForNextRender } from '@/test/mockApi'

setupMockApi()

function renderToday(path = '/') {
  signInForNextRender()
  const router = createMemoryRouter(routes, { initialEntries: [path] })
  render(
    <AppStateProvider>
      <RouterProvider router={router} />
    </AppStateProvider>,
  )
  return router
}

const waitingList = () => screen.findByRole('list', { name: 'Waiting for your answer' })

describe('TodayPage', () => {
  it('leads with how many guests are waiting, and shows the badge in the navigation', async () => {
    renderToday()
    expect(await screen.findByRole('heading', { level: 1, name: 'Four guests are waiting on you.' })).toBeInTheDocument()
    const nav = screen.getAllByRole('navigation', { name: 'Main' })[0]!
    expect(await within(nav).findByRole('link', { name: 'Bookings 4 waiting' })).toBeInTheDocument()
    const requests = within(await waitingList()).getAllByRole('listitem')
    expect(requests.map((row) => within(row).getAllByRole('link')[0]!.textContent)).toEqual(['Linh Tran', 'Marco Rossi', 'Aiko Sato', 'David Kim'])
    expect(requests[3]).toHaveTextContent('Checks in today')
  })

  it('approves a request in place; the headline, badge and ledger follow', async () => {
    renderToday()
    await userEvent.click(await screen.findByRole('button', { name: 'Approve Linh Tran' }))
    expect(await screen.findByText('Approved Linh Tran. They get a confirmation email.')).toBeInTheDocument()
    expect(await screen.findByRole('heading', { level: 1, name: 'Three guests are waiting on you.' })).toBeInTheDocument()
    const deluxe = await screen.findByRole('group', { name: 'Deluxe Double' })
    await waitFor(() => expect(within(deluxe).getByRole('link', { name: /^Linh Tran, booked/ })).toBeInTheDocument())
  })

  it('draws each room’s next 14 nights with booked and waiting stays', async () => {
    renderToday()
    const ledger = await screen.findByRole('region', { name: 'The next 14 nights' })
    const deluxe = await within(ledger).findByRole('group', { name: 'Deluxe Double' })
    expect(within(deluxe).getByRole('link', { name: /^Sarah Lee, booked/ })).toHaveAttribute('href', '/bookings/BK-10468')
    expect(within(deluxe).getByRole('link', { name: /^David Kim, waiting for your answer/ })).toBeInTheDocument()
    expect(within(deluxe).getByRole('link', { name: /^Linh Tran, waiting for your answer/ })).toBeInTheDocument()
    expect(ledger).toHaveTextContent('3 stays tonight')
    expect(within(ledger).getByRole('group', { name: 'Attic Single' })).not.toHaveTextContent(/\w+,/)
  })

  it('shows one branch in the ledger', async () => {
    const router = renderToday('/?branch=b-nhatrang')
    const ledger = await screen.findByRole('region', { name: 'The next 14 nights' })
    await waitFor(() => expect(within(ledger).getAllByRole('group').map((group) => group.getAttribute('aria-label'))).toEqual(['Standard Twin', 'Backpacker Bunk']))
    expect(within(ledger).getByRole('link', { name: /^Aiko Sato, waiting/ })).toBeInTheDocument()
    expect(router.state.location.search).toBe('?branch=b-nhatrang')
  })

  it('says when nothing is waiting', async () => {
    db.bookings.forEach((booking) => {
      if (booking.status === 'PENDING_APPROVAL') booking.status = 'CONFIRMED'
    })
    renderToday()
    expect(await screen.findByRole('heading', { level: 1, name: 'No guests are waiting on you.' })).toBeInTheDocument()
    expect(await screen.findByText('Nothing is waiting. New requests show up here.')).toBeInTheDocument()
  })
})
