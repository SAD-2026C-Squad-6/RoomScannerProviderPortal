import { act, render, screen } from '@testing-library/react'
import userEvent from '@testing-library/user-event'

import { AppStateProvider } from './AppStateProvider'
import { sessionBridge, useSession, type SessionUser } from './session'

const user: SessionUser = {
  id: 'u-1',
  email: 'owner@hotel.vn',
  companyName: 'Sea Breeze',
  role: 'PROVIDER',
  authMethod: 'LOCAL',
  countryOfResidence: 'VN',
  pmsEntitled: false,
}

function SessionProbe() {
  const session = useSession()
  return (
    <div>
      <p>status: {session.status}</p>
      <button onClick={() => session.startSession({ accessToken: 'jwe-1', expiresIn: 900, user })}>sign in</button>
    </div>
  )
}

afterEach(() => sessionBridge.clearAccessToken())

describe('AppStateProvider', () => {
  it('renders its children', () => {
    render(
      <AppStateProvider>
        <p>portal</p>
      </AppStateProvider>,
    )
    expect(screen.getByText('portal')).toBeInTheDocument()
  })

  it('provides the session slice, starting in "restoring"', () => {
    render(
      <AppStateProvider>
        <SessionProbe />
      </AppStateProvider>,
    )
    expect(screen.getByText('status: restoring')).toBeInTheDocument()
  })

  it('lets hooks update the session and reacts to expiry reported by the HTTP library', async () => {
    render(
      <AppStateProvider>
        <SessionProbe />
      </AppStateProvider>,
    )
    await userEvent.click(screen.getByRole('button', { name: 'sign in' }))
    expect(screen.getByText('status: authenticated')).toBeInTheDocument()

    act(() => sessionBridge.notify({ type: 'expired' }))
    expect(screen.getByText('status: anonymous')).toBeInTheDocument()
  })
})
