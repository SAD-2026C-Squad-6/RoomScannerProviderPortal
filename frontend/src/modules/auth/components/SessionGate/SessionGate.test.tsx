import { render, screen } from '@testing-library/react'

import { AppStateProvider } from '@/state'
import { signInForNextRender, setupMockApi } from '@/test/mockApi'

import { useAuthSession } from '../../hooks'
import { SessionGate } from './SessionGate'

setupMockApi()

function Who() {
  const { user, status } = useAuthSession()
  return <p>{user ? `Signed in as ${user.email}` : status}</p>
}

function renderGate() {
  render(
    <AppStateProvider>
      <SessionGate>
        <Who />
      </SessionGate>
    </AppStateProvider>,
  )
}

describe('SessionGate', () => {
  it('shows a splash, then the app signed in', async () => {
    signInForNextRender('desk@sunrise.vn')
    renderGate()
    expect(screen.getByRole('status', { name: 'Checking your sign-in' })).toBeInTheDocument()
    expect(await screen.findByText('Signed in as desk@sunrise.vn')).toBeInTheDocument()
  })

  it('lets the app through signed out when there is no session', async () => {
    renderGate()
    expect(await screen.findByText('anonymous')).toBeInTheDocument()
  })
})
