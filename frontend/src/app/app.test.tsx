import { render, screen, waitFor, within } from '@testing-library/react'
import userEvent from '@testing-library/user-event'
import { createMemoryRouter, RouterProvider, type RouteObject } from 'react-router-dom'

import { AppStateProvider } from '@/state'
import { http, HttpResponse, mockServer, signInForNextRender, setupMockApi } from '@/test/mockApi'

import { routes } from './routes'
import { RouteErrorPage } from './errors/RouteErrorPage'
import { safeReturnTo } from '@/modules/auth'

setupMockApi()

function renderApp(path: string, routeTable: RouteObject[] = routes) {
  const router = createMemoryRouter(routeTable, { initialEntries: [path] })
  render(
    <AppStateProvider>
      <RouterProvider router={router} />
    </AppStateProvider>,
  )
  return router
}

describe('app shell', () => {
  it('sends a visitor to sign in and remembers where they were going', async () => {
    const router = renderApp('/rooms?branch=b-dalat')
    expect(await screen.findByRole('heading', { name: 'Sign in' })).toBeInTheDocument()
    expect(router.state.location.pathname).toBe('/login')
    expect(router.state.location.state).toEqual({ returnTo: '/rooms?branch=b-dalat' })
    expect(screen.getAllByRole('link', { name: 'Create a host account' })[0]).toHaveAttribute('href', '/register')
  })

  it('restores the session and shows the page with the active nav item', async () => {
    signInForNextRender()
    renderApp('/rooms')
    expect(await screen.findByRole('heading', { name: 'Rooms', level: 1 })).toBeInTheDocument()
    const navs = screen.getAllByRole('navigation', { name: 'Main' })
    expect(within(navs[0]!).getByRole('link', { name: 'Rooms' })).toHaveAttribute('aria-current', 'page')
    expect(within(navs[0]!).getByRole('link', { name: 'Search' })).toBeInTheDocument()
    expect(screen.getByRole('link', { name: 'Sunrise Homestay, Your business' })).toBeInTheDocument()
    await waitFor(() => expect(document.title).toBe('Rooms · RoomScanner'))
  })

  it('sends a signed-in user away from the sign-in page', async () => {
    signInForNextRender()
    const router = renderApp('/login')
    expect(await screen.findByRole('heading', { name: 'Today', level: 1 })).toBeInTheDocument()
    expect(router.state.location.pathname).toBe('/')
  })

  it('shows a not-found page inside the shell', async () => {
    signInForNextRender()
    renderApp('/no-such-page')
    expect(await screen.findByRole('heading', { name: 'This page doesn’t exist' })).toBeInTheDocument()
    expect(screen.getByRole('link', { name: 'Go to Today' })).toHaveAttribute('href', '/')
  })

  it('opens More on phones and signs out', async () => {
    signInForNextRender()
    const router = renderApp('/')
    await screen.findByRole('heading', { name: 'Today', level: 1 })
    await userEvent.click(screen.getByRole('button', { name: 'More' }))
    const drawer = await screen.findByRole('dialog', { name: 'More' })
    expect(within(drawer).getByRole('link', { name: 'Discounts' })).toBeInTheDocument()
    expect(within(drawer).getByRole('link', { name: 'Your business' })).toBeInTheDocument()
    await userEvent.click(within(drawer).getByRole('button', { name: 'Sign out' }))
    await waitFor(() => expect(router.state.location.pathname).toBe('/login'))
    expect(sessionStorage.length).toBe(0)
  })

  it('offers a retry when the sign-in check can’t reach the server', async () => {
    mockServer.use(http.post('/api/v1/auth/refresh', () => HttpResponse.json({ code: 'SERVICE_UNAVAILABLE', message: 'down' }, { status: 503 })))
    renderApp('/')
    expect(await screen.findByRole('heading', { name: 'The service isn’t answering' })).toBeInTheDocument()
    mockServer.resetHandlers()
    await userEvent.click(screen.getByRole('button', { name: 'Try again' }))
    expect(await screen.findByRole('heading', { name: 'Sign in' })).toBeInTheDocument()
  })

  it('keeps the app running when a page crashes', async () => {
    function Broken(): never {
      throw new Error('boom')
    }
    renderApp('/', [{ path: '/', element: <Broken />, errorElement: <RouteErrorPage /> }])
    expect(await screen.findByRole('heading', { name: 'Something went wrong on this page' })).toBeInTheDocument()
    expect(screen.getByRole('button', { name: 'Try again' })).toBeInTheDocument()
  })
})

describe('safeReturnTo', () => {
  it.each([
    ['/rooms?x=1', '/rooms?x=1'],
    ['//evil.example', '/'],
    ['https://evil.example', '/'],
    [undefined, '/'],
  ])('%s → %s', (value, expected) => {
    expect(safeReturnTo(value)).toBe(expected)
  })
})
