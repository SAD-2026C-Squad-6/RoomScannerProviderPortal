import { render, screen } from '@testing-library/react'
import userEvent from '@testing-library/user-event'
import { StrictMode } from 'react'
import { MemoryRouter } from 'react-router-dom'

import { http, HttpResponse, mockServer, setupMockApi } from '@/test/mockApi'

import { ActivationStatus } from './ActivationStatus'

setupMockApi()

function renderStatus(token: string | null) {
  render(
    <StrictMode>
      <MemoryRouter>
        <ActivationStatus token={token} />
      </MemoryRouter>
    </StrictMode>,
  )
}

describe('ActivationStatus', () => {
  it('confirms the email once, even when mounted twice (PP-REG-S03)', async () => {
    let calls = 0
    mockServer.events.on('request:start', ({ request }) => {
      if (request.url.endsWith('/auth/activate')) calls += 1
    })
    renderStatus('good-token-1')
    expect(screen.getByRole('heading', { name: 'Confirming your email…' })).toBeInTheDocument()
    expect(await screen.findByRole('heading', { name: 'Your account is ready' })).toBeInTheDocument()
    expect(screen.getByRole('link', { name: 'Go to sign in' })).toHaveAttribute('href', '/login')
    expect(calls).toBe(1)
    mockServer.events.removeAllListeners()
  })

  it('offers a new link when this one expired', async () => {
    renderStatus('expired-token')
    expect(await screen.findByRole('heading', { name: 'This link has expired' })).toBeInTheDocument()
    await userEvent.type(screen.getByLabelText('Email you signed up with'), 'hello@sunrise.vn')
    await userEvent.click(screen.getByRole('button', { name: 'Send a new link' }))
    expect(await screen.findByText('hello@sunrise.vn')).toBeInTheDocument()
    // The form went away, so focus moves to the message that replaced it.
    expect(screen.getByRole('status')).toHaveFocus()
  })

  it('sends a used link to sign in', async () => {
    renderStatus('used-token')
    expect(await screen.findByRole('heading', { name: 'Your email is probably confirmed already' })).toBeInTheDocument()
  })

  it('explains a link without its token', () => {
    renderStatus(null)
    expect(screen.getByRole('heading', { name: 'This link doesn’t work' })).toBeInTheDocument()
  })

  it('lets the host try again when the service is down', async () => {
    let down = true
    mockServer.use(http.post('/api/v1/auth/activate', () => (down ? HttpResponse.json({ code: 'SERVICE_UNAVAILABLE', message: 'Down' }, { status: 503 }) : HttpResponse.json({ email: 'a@b.vn' }))))
    renderStatus('good-token-2')
    await userEvent.click(await screen.findByRole('button', { name: 'Try again' }))
    down = false
    await userEvent.click(await screen.findByRole('button', { name: 'Try again' }))
    expect(await screen.findByRole('heading', { name: 'Your account is ready' })).toBeInTheDocument()
  })
})
