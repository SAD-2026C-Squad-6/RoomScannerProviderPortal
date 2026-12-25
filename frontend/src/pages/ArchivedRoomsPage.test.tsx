import { render, screen, within } from '@testing-library/react'
import { MemoryRouter } from 'react-router-dom'

import { db } from '@/mocks'
import { authorizeMockApi, setupMockApi } from '@/test/mockApi'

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

  it('explains an empty archive', async () => {
    db.archivedRooms.length = 0
    renderPage()
    expect(await screen.findByText('No archived rooms')).toBeInTheDocument()
  })
})
