import { render, screen, waitFor } from '@testing-library/react'
import userEvent from '@testing-library/user-event'
import { MemoryRouter } from 'react-router-dom'

import { useSessionState, AppStateProvider } from '@/state'
import { http, HttpResponse, mockServer, setupMockApi } from '@/test/mockApi'

import { LoginForm } from './LoginForm'

setupMockApi()

function Status() {
  const { status, user } = useSessionState()
  return <p data-testid="status">{status === 'authenticated' ? `in:${user?.email}` : status}</p>
}

function renderForm() {
  render(
    <AppStateProvider>
      <MemoryRouter>
        <LoginForm />
        <Status />
      </MemoryRouter>
    </AppStateProvider>,
  )
}

async function signIn(identifier: string, password: string) {
  await userEvent.type(screen.getByLabelText('Email or phone'), identifier)
  await userEvent.type(screen.getByLabelText('Password'), password)
  await userEvent.click(screen.getByRole('button', { name: 'Sign in' }))
}

describe('LoginForm', () => {
  it('signs in with email', async () => {
    renderForm()
    await signIn('Owner@Sunrise.vn', 'secret')
    await waitFor(() => expect(screen.getByTestId('status')).toHaveTextContent('in:owner@sunrise.vn'))
  })

  it('signs in with a phone in the registered form', async () => {
    let sent: unknown
    mockServer.events.on('request:start', async ({ request }) => {
      if (request.url.endsWith('/auth/login')) sent = await request.clone().json()
    })
    renderForm()
    await signIn('+84 912 345 678', 'secret')
    await waitFor(() => expect(screen.getByTestId('status')).toHaveTextContent('in:'))
    expect(sent).toMatchObject({ identifierType: 'PHONE', identifier: '+84912345678' })
    mockServer.events.removeAllListeners()
  })

  it('checks the fields before sending', async () => {
    renderForm()
    await userEvent.type(screen.getByLabelText('Email or phone'), '0912345678')
    await userEvent.click(screen.getByRole('button', { name: 'Sign in' }))
    expect(screen.getByLabelText('Email or phone')).toHaveAccessibleDescription(/Start a phone number with its country code/)
    expect(screen.getByLabelText('Password')).toHaveAccessibleDescription('Enter your password.')
  })

  it('counts down tries, then pauses sign-in (PP-LOGIN-M02)', async () => {
    renderForm()
    await signIn('a@b.vn', 'wrong')
    expect(await screen.findByRole('alert')).toHaveTextContent('That email or phone and password don’t match. 4 of 5 tries left')
    for (let attempt = 0; attempt < 4; attempt += 1) await userEvent.click(await screen.findByRole('button', { name: 'Sign in' }))
    // Five round trips with mock latency: allow for a busy test run.
    await waitFor(() => expect(screen.getByRole('alert')).toHaveTextContent(/Sign-in is paused for (5\d|60) seconds/), { timeout: 3000 })
    expect(screen.getByRole('button', { name: 'Sign in' })).toBeDisabled()
  })

  it('tells an unavailable service apart from wrong details (PP-LOGIN-U06)', async () => {
    renderForm()
    await signIn('unavailable@b.vn', 'x')
    const alert = await screen.findByRole('alert')
    expect(alert).toHaveTextContent('Sign-in isn’t working right now. Your details weren’t checked')
    expect(alert).not.toHaveTextContent('don’t match')
  })

  it('offers to resend the confirmation link', async () => {
    renderForm()
    await signIn('inactive@b.vn', 'x')
    expect(await screen.findByRole('alert')).toHaveTextContent('Confirm your email first. We sent a link to inactive@b.vn')
    await userEvent.click(screen.getByRole('button', { name: 'Send the link again' }))
    expect(await screen.findByRole('button', { name: 'Link sent' })).toBeDisabled()
  })

  it('points Google accounts to Google sign-in', async () => {
    renderForm()
    await signIn('google@b.vn', 'x')
    expect(await screen.findByRole('alert')).toHaveTextContent('This account signs in with Google.')
  })

  it('says when the connection is down', async () => {
    mockServer.use(http.post('/api/v1/auth/login', () => HttpResponse.error()))
    renderForm()
    await signIn('a@b.vn', 'x')
    expect(await screen.findByRole('alert')).toHaveTextContent('Can’t reach RoomScanner.')
  })
})
