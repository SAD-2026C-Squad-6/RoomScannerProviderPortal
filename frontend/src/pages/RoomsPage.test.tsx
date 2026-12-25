import { render, screen, within } from '@testing-library/react'
import userEvent from '@testing-library/user-event'
import { MemoryRouter, Route, Routes, useLocation } from 'react-router-dom'

import { db } from '@/mocks'
import { authorizeMockApi, http, HttpResponse, mockServer, setupMockApi } from '@/test/mockApi'

import RoomsPage from './RoomsPage'

setupMockApi()
beforeEach(authorizeMockApi)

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

describe('RoomsPage branches', () => {
  it('lists the branches and filters by one from the URL', async () => {
    renderPage('/rooms?branch=b-nhatrang')
    const list = await screen.findByRole('list', { name: 'Branches' })
    expect(within(list).getAllByRole('listitem')).toHaveLength(1)
    expect(within(list).getByRole('heading', { name: 'Sunrise Nha Trang' })).toBeInTheDocument()
  })

  it('adds a branch and switches to it', async () => {
    renderPage()
    await userEvent.click(await screen.findByRole('button', { name: 'Add branch' }))
    await userEvent.type(await screen.findByLabelText('Branch name'), 'Sunrise Hanoi')
    await userEvent.type(screen.getByRole('combobox', { name: 'City' }), 'Han')
    await userEvent.click(await screen.findByRole('option', { name: /Hanoi/ }))
    await userEvent.type(screen.getByLabelText('Street address'), '8 Hang Bac')
    await userEvent.click(screen.getByRole('button', { name: 'Save branch' }))
    expect(await screen.findByText('Sunrise Hanoi is added. Now add the rooms guests can book there.')).toBeInTheDocument()
    expect(await screen.findByRole('heading', { name: 'Sunrise Hanoi' })).toBeInTheDocument()
    expect(screen.getByLabelText('url')).toHaveTextContent(/branch=/)
    expect(screen.queryByRole('button', { name: 'Save branch' })).not.toBeInTheDocument()
  })

  it('opens the first-branch form for a new provider, with no way to skip it', async () => {
    db.branches.length = 0
    renderPage()
    expect(await screen.findByRole('heading', { name: 'Add your first branch' })).toBeInTheDocument()
    expect(screen.queryByRole('button', { name: 'Close' })).not.toBeInTheDocument()
    expect(screen.queryByRole('button', { name: 'Add branch' })).not.toBeInTheDocument()
  })

  it('offers Try again when branches don’t load', async () => {
    mockServer.use(http.get('/api/v1/catalogue/branches', () => HttpResponse.json({ code: 'SERVICE_UNAVAILABLE', message: 'Down' }, { status: 503 })))
    renderPage()
    // The client retries a GET on 503 before showing the error.
    expect(await screen.findByRole('button', { name: 'Try again' }, { timeout: 8000 })).toBeInTheDocument()
  })
})
