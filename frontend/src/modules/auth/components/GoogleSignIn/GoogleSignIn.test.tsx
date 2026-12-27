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
  return <GoogleCallback code={params.get('code')} providerError={params.get('error')} returnedState={params.get('state')} />
}

function Who() {
  const { user } = useSessionState()
  return <p>{user ? `signed in as ${user.email}` : 'signed out'}</p>
}

function renderCallback(search: string, savedState = 'mine') {
  sessionStorage.setItem('rs-google-state', savedState)
  render(
    <StrictMode>
      <AppStateProvider>
        <MemoryRouter initialEntries={[`/auth/google/callback${search}`]}>
          <Routes>
            <Route path="/auth/google/callback" element={<Callback />} />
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
  it('links to Google and remembers the sign-in and where the host was going', async () => {
    render(
      <MemoryRouter initialEntries={[{ pathname: '/login', state: { returnTo: '/rooms' } }]}>
        <GoogleSignInButton intent="sign-in" />
      </MemoryRouter>,
    )
    const link = screen.getByRole('link', { name: 'Continue with Google' })
    const url = new URL(link.getAttribute('href')!)
    expect(url.host).toBe('accounts.google.com')
    link.addEventListener('click', (event) => event.preventDefault())
    await userEvent.click(link)
    expect(sessionStorage.getItem('rs-return-to')).toBe('/rooms')
    expect(sessionStorage.getItem('rs-google-state')).toBe(url.searchParams.get('state'))
  })

  it('signs a returning host in once and goes back where they were (LOGIN-U01)', async () => {
    let exchanges = 0
    mockServer.events.on('request:start', ({ request }) => {
      if (request.url.endsWith('/auth/sso/google/signin')) exchanges += 1
    })
    rememberReturnTo('/rooms')
    renderCallback('?code=returning-1&state=mine')
    expect(await screen.findByRole('heading', { name: 'Rooms' })).toBeInTheDocument()
    expect(screen.getByText('signed in as owner.google@gmail.com')).toBeInTheDocument()
    expect(exchanges).toBe(1)
    mockServer.events.removeAllListeners()
  })

  it('sends a new Google user to finish setting up (PP-REG-U02)', async () => {
    renderCallback('?code=new-1&state=mine')
    expect(await screen.findByRole('heading', { name: 'Finish setting up' })).toBeInTheDocument()
    expect(screen.getByText('signed out')).toBeInTheDocument()
  })

  it('says when the host backed out on Google', () => {
    renderCallback('?error=access_denied')
    expect(screen.getByRole('heading', { name: 'Google sign-in was cancelled' })).toBeInTheDocument()
  })

  it('does not use a code from a sign-in this tab didn’t start', async () => {
    let exchanges = 0
    mockServer.events.on('request:start', ({ request }) => {
      if (request.url.endsWith('/auth/sso/google/signin')) exchanges += 1
    })
    renderCallback('?code=returning-2&state=theirs')
    expect(await screen.findByRole('heading', { name: 'That Google sign-in didn’t finish' })).toBeInTheDocument()
    expect(screen.getByText('signed out')).toBeInTheDocument()
    expect(exchanges).toBe(0)
    mockServer.events.removeAllListeners()
  })

  it('says when a password account already uses the email', async () => {
    renderCallback('?code=taken-1&state=mine')
    expect(await screen.findByRole('heading', { name: 'This email already has an account' })).toBeInTheDocument()
    expect(screen.getByText('signed out')).toBeInTheDocument()
  })

  it('says when the code ran out', async () => {
    renderCallback('?code=expired-1&state=mine')
    expect(await screen.findByRole('heading', { name: 'That Google sign-in didn’t finish' })).toBeInTheDocument()
  })
})
