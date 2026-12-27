import { render, screen } from '@testing-library/react'
import userEvent from '@testing-library/user-event'
import { MemoryRouter } from 'react-router-dom'

import { AppStateProvider, useSessionState } from '@/state'
import { mockServer, setupMockApi } from '@/test/mockApi'

import { rememberReturnTo } from '../../returnTo'
import { CompleteProfileForm } from './CompleteProfileForm'

setupMockApi()

function Who() {
  const { user } = useSessionState()
  return <p>{user ? `signed in as ${user.email}` : 'signed out'}</p>
}

function renderForm(registrationToken: string | null, onCancel = vi.fn()) {
  if (registrationToken) sessionStorage.setItem('rs-google-signup', JSON.stringify({ registrationToken, email: 'new.host@gmail.com', expiresAt: Date.now() + 600_000 }))
  render(
    <AppStateProvider>
      <MemoryRouter>
        <CompleteProfileForm onCancel={onCancel} />
        <Who />
      </MemoryRouter>
    </AppStateProvider>,
  )
  return onCancel
}

async function fillIn(phone = '81 234 5678') {
  await userEvent.type(screen.getByLabelText('Business name'), 'Lotus Stay')
  await userEvent.type(screen.getByRole('combobox', { name: 'Country of residence' }), 'thai')
  await userEvent.click(await screen.findByRole('option', { name: /Thailand/ }))
  await userEvent.type(screen.getByRole('textbox', { name: 'Phone number' }), phone)
  await userEvent.type(screen.getByLabelText('Business address'), '9 Nimman Rd, Chiang Mai')
}

afterEach(() => sessionStorage.clear())

describe('CompleteProfileForm', () => {
  it('asks only for business details, no password, then for Google once more (PP-REG-U02)', async () => {
    let sent: unknown
    mockServer.events.on('request:start', async ({ request }) => {
      if (request.url.endsWith('/auth/sso/google/register')) sent = await request.clone().json()
    })
    rememberReturnTo('/rooms')
    renderForm('token-1')
    expect(screen.getByText('new.host@gmail.com')).toBeInTheDocument()
    expect(screen.queryByLabelText(/password/i)).not.toBeInTheDocument()
    await fillIn()
    await userEvent.click(screen.getByRole('button', { name: 'Finish setup' }))
    expect(await screen.findByRole('heading', { name: 'Your account is ready' })).toHaveFocus()
    expect(screen.getByText('new.host@gmail.com')).toBeInTheDocument()
    expect(screen.getByText('signed out')).toBeInTheDocument()
    expect(sent).toEqual({ registrationToken: 'token-1', phoneDialCode: '+66', phoneNumber: '812345678', country: 'TH', companyName: 'Lotus Stay', address: '9 Nimman Rd, Chiang Mai' })
    expect(sessionStorage.getItem('rs-google-signup')).toBeNull()
    const link = screen.getByRole('link', { name: 'Continue with Google' })
    link.addEventListener('click', (event) => event.preventDefault())
    await userEvent.click(link)
    expect(sessionStorage.getItem('rs-google-state')).toBe(new URL(link.getAttribute('href')!).searchParams.get('state'))
    expect(sessionStorage.getItem('rs-return-to')).toBe('/rooms')
    mockServer.events.removeAllListeners()
  })

  it('keeps the form when the phone number is taken', async () => {
    renderForm('token-3')
    await fillIn('999 111 222')
    await userEvent.click(screen.getByRole('button', { name: 'Finish setup' }))
    expect(await screen.findByText('Another account already uses this phone number.')).toBeInTheDocument()
    expect(screen.getByLabelText('Business name')).toHaveValue('Lotus Stay')
    expect(sessionStorage.getItem('rs-google-signup')).not.toBeNull()
  })

  it('says when the sign-up step ran out', async () => {
    renderForm('token-expired')
    await fillIn()
    await userEvent.click(screen.getByRole('button', { name: 'Finish setup' }))
    expect(await screen.findByRole('heading', { name: 'This sign-up step has ended' })).toBeInTheDocument()
  })

  it('explains when opened without a Google sign-up', () => {
    renderForm(null)
    expect(screen.getByRole('heading', { name: 'This sign-up step has ended' })).toBeInTheDocument()
  })

  it('cancels and drops the sign-up', async () => {
    const onCancel = renderForm('token-2')
    await userEvent.click(screen.getByRole('button', { name: 'Cancel' }))
    expect(onCancel).toHaveBeenCalled()
    expect(sessionStorage.getItem('rs-google-signup')).toBeNull()
  })
})
