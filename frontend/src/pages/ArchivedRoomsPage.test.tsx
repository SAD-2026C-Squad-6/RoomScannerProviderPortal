import { render, screen, within } from '@testing-library/react'
import userEvent from '@testing-library/user-event'
import { MemoryRouter } from 'react-router-dom'

import { endpoints } from '@/config/endpoints'
import { db } from '@/mocks'
import { authorizeMockApi, http, HttpResponse, mockServer, setupMockApi } from '@/test/mockApi'

import ArchivedRoomsPage from './ArchivedRoomsPage'

setupMockApi()
beforeEach(authorizeMockApi)

function renderPage() {
  render(
    <MemoryRouter>
      <ArchivedRoomsPage />
    </MemoryRouter>,
  )
}

describe('ArchivedRoomsPage', () => {
  it('lists archived rooms with their branch and date, read-only (PP-ROOM-S04)', async () => {
    renderPage()
    const list = await screen.findByRole('region', { name: 'Archived rooms' })
    const rows = within(list).getAllByRole('listitem')
    expect(rows).toHaveLength(2)
    expect(rows[0]).toHaveTextContent('Old Loft')
    expect(rows[0]).toHaveTextContent('Archived 2 Nov 2026')
    expect(await within(list).findByText('Sunrise Da Lat, double bed, sleeps 2 guests')).toBeInTheDocument()
    expect(within(list).queryByRole('button')).not.toBeInTheDocument()
  })

  it('says when more rooms couldn’t load, and tries again', async () => {
    const [first] = db.archivedRooms
    db.archivedRooms = Array.from({ length: 21 }, (_, index) => ({ ...first!, roomId: `r-old-${index}`, name: `Old ${index + 1}` }))
    let failing = true
    mockServer.use(
      http.get(endpoints.catalogue.archivedRooms, ({ request }) =>
        failing && new URL(request.url).searchParams.has('cursor') ? HttpResponse.json({ code: 'INTERNAL', message: 'Boom' }, { status: 500 }) : undefined,
      ),
    )
    renderPage()
    await userEvent.click(await screen.findByRole('button', { name: 'Show more rooms' }))
    expect(await screen.findByRole('alert')).toHaveTextContent('More rooms couldn’t load.')
    failing = false
    await userEvent.click(screen.getByRole('button', { name: 'Try again' }))
    expect(await screen.findByText('Old 21')).toBeInTheDocument()
    expect(screen.queryByRole('alert')).not.toBeInTheDocument()
  })

  it('waits for the branches instead of showing rooms without one', async () => {
    mockServer.use(http.get(endpoints.catalogue.branches, () => HttpResponse.json({ code: 'INTERNAL', message: 'Boom' }, { status: 500 }), { once: true }))
    renderPage()
    await userEvent.click(await screen.findByRole('button', { name: 'Try again' }))
    expect(await screen.findByText('Sunrise Da Lat, double bed, sleeps 2 guests')).toBeInTheDocument()
  })

  it('explains an empty archive', async () => {
    db.archivedRooms.length = 0
    renderPage()
    expect(await screen.findByText('No archived rooms')).toBeInTheDocument()
  })
})
