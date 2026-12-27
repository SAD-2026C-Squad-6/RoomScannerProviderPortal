import { render, screen, waitFor } from '@testing-library/react'
import userEvent from '@testing-library/user-event'
import { MemoryRouter } from 'react-router-dom'

import { endpoints } from '@/config/endpoints'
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
      if (request.url.endsWith(endpoints.auth.login)) sent = await request.clone().json()
    })
    renderForm()
    await signIn('+84 912 345 678', 'secret')
    await waitFor(() => expect(screen.getByTestId('status')).toHaveTextContent('in:'))
    expect(sent).toEqual({ phoneDialCode: '+84', phoneNumber: '912345678', password: 'secret' })
    mockServer.events.removeAllListeners()
  })

  it('checks the fields before sending', async () => {
    renderForm()
    await userEvent.type(screen.getByLabelText('Email or phone'), '0912345678')
    await userEvent.click(screen.getByRole('button', { name: 'Sign in' }))
    expect(screen.getByLabelText('Email or phone')).toHaveAccessibleDescription(/Start a phone number with its country code/)
    expect(screen.getByLabelText('Password')).toHaveAccessibleDescription('Enter your password.')
  })

  const tryAgain = async () => userEvent.click(await screen.findByRole('button', { name: 'Sign in' }))

  it('counts down tries, then says the account is restricted (PP-LOGIN-M02)', async () => {
    renderForm()
    await signIn('a@b.vn', 'wrong')
    expect(await screen.findByRole('alert')).toHaveTextContent('That email or phone and password don’t match. 4 of 5 tries left')
    for (let attempt = 0; attempt < 4; attempt += 1) await tryAgain()
    // Five round trips with mock latency: allow for a busy test run.
    await waitFor(() => expect(screen.getByRole('alert')).toHaveTextContent('This account is temporarily restricted'), { timeout: 3000 })
    // Another account can still sign in.
    expect(screen.getByRole('button', { name: 'Sign in' })).toBeEnabled()
  })

  it('forgets old tries like the server, and never says "0 left"', async () => {
    mockServer.use(http.post(endpoints.auth.login, () => HttpResponse.json({ status: 401 }, { status: 401 })))
    const clock = vi.spyOn(Date, 'now')
    const start = 1_800_000_000_000
    clock.mockReturnValue(start)
    try {
      renderForm()
      await signIn('nobody@b.vn', 'x')
      await waitFor(() => expect(screen.getByRole('alert')).toHaveTextContent('4 of 5 tries left'))
      clock.mockReturnValue(start + 59_000)
      await tryAgain()
      await waitFor(() => expect(screen.getByRole('alert')).toHaveTextContent('3 of 5 tries left'))
      clock.mockReturnValue(start + 59_000 + 60_000)
      await tryAgain()
      await waitFor(() => expect(screen.getByRole('alert')).toHaveTextContent('4 of 5 tries left'))
      for (const left of [3, 2, 1]) {
        await tryAgain()
        await waitFor(() => expect(screen.getByRole('alert')).toHaveTextContent(`${left} of 5 tries left`))
      }
      await tryAgain()
      await waitFor(() => expect(screen.getByRole('alert')).not.toHaveTextContent('tries left'))
      expect(screen.getByRole('alert')).toHaveTextContent('don’t match')
    } finally {
      clock.mockRestore()
    }
  })

  it('counts down the gateway’s rate limit before letting the host try again', async () => {
    renderForm()
    await signIn('busy@b.vn', 'x')
    expect(await screen.findByRole('alert')).toHaveTextContent(/Too many requests. Wait [45] seconds/)
    expect(screen.getByRole('button', { name: 'Sign in' })).toBeDisabled()
  })

  it('shows the server’s message under a malformed email', async () => {
    const errors = { email: { code: 'INVALID_FORMAT', message: 'Invalid email format' } }
    mockServer.use(http.post(endpoints.auth.login, () => HttpResponse.json({ status: 400, errors }, { status: 400 })))
    renderForm()
    await signIn('a@b', 'x')
    await waitFor(() => expect(screen.getByLabelText('Email or phone')).toHaveAccessibleDescription(/Invalid email format/))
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

  it('offers it after signing in with a phone number too', async () => {
    mockServer.use(http.post(endpoints.auth.login, () => HttpResponse.json({ detail: 'Your account is not activated yet.' }, { status: 403 })))
    renderForm()
    await signIn('+84 912 345 678', 'x')
    expect(await screen.findByRole('alert')).toHaveTextContent('Confirm your email first. We sent a link to your email')
    await userEvent.click(screen.getByRole('button', { name: 'Send the link again' }))
    expect(await screen.findByRole('button', { name: 'Link sent' })).toBeDisabled()
  })

  it('reminds Google accounts to use Google, as the server doesn’t tell them apart', async () => {
    renderForm()
    await signIn('a@b.vn', 'wrong')
    expect(await screen.findByRole('alert')).toHaveTextContent('Signed up with Google? Use Continue with Google instead.')
  })

  it('says when the connection is down', async () => {
    mockServer.use(http.post(endpoints.auth.login, () => HttpResponse.error()))
    renderForm()
    await signIn('a@b.vn', 'x')
    expect(await screen.findByRole('alert')).toHaveTextContent('Can’t reach RoomScanner.')
  })
})
