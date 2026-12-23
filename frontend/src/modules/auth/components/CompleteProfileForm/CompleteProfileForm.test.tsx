import { render, screen, waitFor } from '@testing-library/react'
import userEvent from '@testing-library/user-event'
import { MemoryRouter } from 'react-router-dom'

import { AppStateProvider, useSessionState } from '@/state'
import { mockServer, setupMockApi } from '@/test/mockApi'

import { CompleteProfileForm } from './CompleteProfileForm'

setupMockApi()

function Who() {
  const { user } = useSessionState()
  return <p>{user ? `signed in as ${user.email}` : 'signed out'}</p>
}

function renderForm(ticket: string | null, onCancel = vi.fn()) {
  if (ticket) sessionStorage.setItem('rs-google-signup', JSON.stringify({ ticket, email: 'new.host@gmail.com', expiresAt: Date.now() + 600_000 }))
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

async function fillIn() {
  await userEvent.type(screen.getByLabelText('Business name'), 'Lotus Stay')
  await userEvent.type(screen.getByRole('combobox', { name: 'Country of residence' }), 'thai')
  await userEvent.click(await screen.findByRole('option', { name: /Thailand/ }))
  await userEvent.type(screen.getByRole('textbox', { name: 'Phone number' }), '81 234 5678')
  await userEvent.type(screen.getByLabelText('Business address'), '9 Nimman Rd, Chiang Mai')
}

afterEach(() => sessionStorage.clear())

describe('CompleteProfileForm', () => {
  it('asks only for business details, no password, then signs in (PP-REG-U02)', async () => {
    let sent: unknown
    mockServer.events.on('request:start', async ({ request }) => {
      if (request.url.endsWith('/auth/sso/complete')) sent = await request.clone().json()
    })
    renderForm('ticket-1')
    expect(screen.getByText('new.host@gmail.com')).toBeInTheDocument()
    expect(screen.queryByLabelText(/password/i)).not.toBeInTheDocument()
    await fillIn()
    await userEvent.click(screen.getByRole('button', { name: 'Finish setup' }))
    await waitFor(() => expect(screen.getByText('signed in as new.host@gmail.com')).toBeInTheDocument())
    expect(sent).toEqual({ ticket: 'ticket-1', phone: '+66812345678', residenceCountry: 'TH', companyName: 'Lotus Stay', address: '9 Nimman Rd, Chiang Mai' })
    expect(sessionStorage.getItem('rs-google-signup')).toBeNull()
    mockServer.events.removeAllListeners()
  })

  it('says when the sign-up step ran out', async () => {
    renderForm('ticket-expired')
    await fillIn()
    await userEvent.click(screen.getByRole('button', { name: 'Finish setup' }))
    expect(await screen.findByRole('heading', { name: 'This sign-up step has ended' })).toBeInTheDocument()
  })

  it('explains when opened without a Google sign-up', () => {
    renderForm(null)
    expect(screen.getByRole('heading', { name: 'This sign-up step has ended' })).toBeInTheDocument()
  })

  it('cancels and drops the sign-up', async () => {
    const onCancel = renderForm('ticket-2')
    await userEvent.click(screen.getByRole('button', { name: 'Cancel' }))
    expect(onCancel).toHaveBeenCalled()
    expect(sessionStorage.getItem('rs-google-signup')).toBeNull()
  })
})
