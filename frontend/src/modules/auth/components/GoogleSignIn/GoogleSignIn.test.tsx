import { render, screen } from '@testing-library/react'
import userEvent from '@testing-library/user-event'
import { StrictMode } from 'react'
import { MemoryRouter, Route, Routes, useSearchParams } from 'react-router-dom'

import { AppStateProvider, useSessionState } from '@/state'
import { mockServer, setupMockApi } from '@/test/mockApi'

import { rememberReturnTo } from '../../returnTo'
import { GoogleCallback } from './GoogleCallback'
import { GoogleSignInButton } from './GoogleSignInButton'

setupMockApi()

function Callback() {
  const [params] = useSearchParams()
  return <GoogleCallback code={params.get('code')} providerError={params.get('error')} />
}

function Who() {
  const { user } = useSessionState()
  return <p>{user ? `signed in as ${user.email}` : 'signed out'}</p>
}

function renderCallback(search: string) {
  render(
    <StrictMode>
      <AppStateProvider>
        <MemoryRouter initialEntries={[`/auth/sso/callback${search}`]}>
          <Routes>
            <Route path="/auth/sso/callback" element={<Callback />} />
            <Route path="/" element={<h1>Today</h1>} />
            <Route path="/rooms" element={<h1>Rooms</h1>} />
            <Route path="/auth/complete-profile" element={<h1>Finish setting up</h1>} />
          </Routes>
          <Who />
        </MemoryRouter>
      </AppStateProvider>
    </StrictMode>,
  )
}

afterEach(() => sessionStorage.clear())

describe('Google sign-in', () => {
  it('links to the gateway and remembers where the host was going', async () => {
    render(
      <MemoryRouter initialEntries={[{ pathname: '/login', state: { returnTo: '/rooms' } }]}>
        <GoogleSignInButton intent="sign-in" />
      </MemoryRouter>,
    )
    const link = screen.getByRole('link', { name: 'Continue with Google' })
    expect(link).toHaveAttribute('href', '/api/v1/auth/sso/google')
    link.addEventListener('click', (event) => event.preventDefault())
    await userEvent.click(link)
    expect(sessionStorage.getItem('rs-return-to')).toBe('/rooms')
  })

  it('signs a returning host in once and goes back where they were (LOGIN-U01)', async () => {
    let exchanges = 0
    mockServer.events.on('request:start', ({ request }) => {
      if (request.url.endsWith('/auth/sso/exchange')) exchanges += 1
    })
    rememberReturnTo('/rooms')
    renderCallback('?code=returning-1')
    expect(await screen.findByRole('heading', { name: 'Rooms' })).toBeInTheDocument()
    expect(screen.getByText('signed in as owner.google@gmail.com')).toBeInTheDocument()
    expect(exchanges).toBe(1)
    mockServer.events.removeAllListeners()
  })

  it('sends a new Google user to finish setting up (PP-REG-U02)', async () => {
    renderCallback('?code=new-1')
    expect(await screen.findByRole('heading', { name: 'Finish setting up' })).toBeInTheDocument()
    expect(screen.getByText('signed out')).toBeInTheDocument()
  })

  it('says when the host backed out on Google', () => {
    renderCallback('?error=access_denied')
    expect(screen.getByRole('heading', { name: 'Google sign-in was cancelled' })).toBeInTheDocument()
  })

  it('says when the code ran out', async () => {
    renderCallback('?code=expired-1')
    expect(await screen.findByRole('heading', { name: 'That Google sign-in didn’t finish' })).toBeInTheDocument()
  })
})
