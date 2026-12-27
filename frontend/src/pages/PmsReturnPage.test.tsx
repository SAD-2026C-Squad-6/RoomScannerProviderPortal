import { render, screen, waitFor, within } from '@testing-library/react'
import userEvent from '@testing-library/user-event'
import { createMemoryRouter, MemoryRouter, RouterProvider } from 'react-router-dom'

import { routes } from '@/app/routes'
import { endpoints } from '@/config/endpoints'
import { db, mockTiming } from '@/mocks'
import { PmsReturnPanel } from '@/modules/profile'
import { AppStateProvider } from '@/state'
import { authorizeMockApi, http, HttpResponse, mockServer, setupMockApi, signInForNextRender } from '@/test/mockApi'

setupMockApi()

const settleMs = mockTiming.settleMs
beforeEach(() => {
  mockTiming.settleMs = 10
})
afterEach(() => {
  mockTiming.settleMs = settleMs
})

function renderApp(path: string) {
  signInForNextRender()
  const router = createMemoryRouter(routes, { initialEntries: [path] })
  render(
    <AppStateProvider>
      <RouterProvider router={router} />
    </AppStateProvider>,
  )
  return router
}

const planCard = () => screen.findByRole('region', { name: 'PMS plan' })

describe('PMS plan (PP-PMS-S01)', () => {
  it('pays for a year, waits for the confirmation, then shows the paid year on the profile', async () => {
    const router = renderApp('/profile')
    const card = await planCard()
    expect(await within(card).findByText('Not subscribed')).toBeInTheDocument()
    await userEvent.click(within(card).getByRole('button', { name: /^Subscribe for USD\s200 a year$/ }))

    await waitFor(() => expect(router.state.location.pathname).toBe('/profile/pms/return'))
    expect(router.state.location.search).toBe('?status=success')
    expect(await screen.findByRole('heading', { name: 'Your PMS plan is active.' })).toBeInTheDocument()
    expect(db.pms.status).toBe('ACTIVE')

    await userEvent.click(screen.getByRole('link', { name: 'Back to Your business' }))
    const after = await planCard()
    expect(await within(after).findByText('Active')).toBeInTheDocument()
    expect(after).toHaveTextContent(/Paid from \d{1,2} \w{3} \d{4} to \d{1,2} \w{3} \d{4}\./)
    expect(within(after).queryByRole('button')).not.toBeInTheDocument()
  })

  it('offers to renew an expired plan', async () => {
    db.pms = { ...db.pms, status: 'EXPIRED', periodStart: '2025-12-01T00:00:00Z', periodEnd: '2026-12-01T00:00:00Z' }
    renderApp('/profile')
    const card = await planCard()
    expect(await within(card).findByText('Expired')).toBeInTheDocument()
    expect(card).toHaveTextContent('Ended on 1 Dec 2026.')
    expect(within(card).getByRole('button', { name: /^Renew for USD\s200 a year$/ })).toBeInTheDocument()
  })

  it('says nothing was charged when the payment page can’t be opened, and lets the host try again', async () => {
    mockServer.use(http.post(endpoints.account.pmsCheckout, () => HttpResponse.json({ status: 503, detail: 'The PMS subscription is temporarily unavailable.' }, { status: 503 }), { once: true }))
    renderApp('/profile')
    const card = await planCard()
    const subscribe = await within(card).findByRole('button', { name: /^Subscribe/ })
    await userEvent.click(subscribe)
    expect(await within(card).findByText('The payment page couldn’t be opened. You haven’t been charged. Try again in a minute.')).toBeInTheDocument()

    await userEvent.click(subscribe)
    expect(await screen.findByRole('heading', { name: 'Your PMS plan is active.' })).toBeInTheDocument()
  })

  it('shows the plan instead of paying twice when it was paid for in another tab', async () => {
    renderApp('/profile')
    const card = await planCard()
    const subscribe = await within(card).findByRole('button', { name: /^Subscribe/ })
    db.pms = { ...db.pms, status: 'ACTIVE', periodStart: '2026-12-01T00:00:00Z', periodEnd: '2027-12-01T00:00:00Z' }
    await userEvent.click(subscribe)
    expect(await within(card).findByText('Active')).toBeInTheDocument()
    expect(card).toHaveTextContent('Paid from 1 Dec 2026 to 1 Dec 2027.')
  })

  it('says nothing was charged when checkout was cancelled', async () => {
    renderApp('/profile/pms/return?status=cancelled')
    expect(await screen.findByRole('heading', { name: 'Checkout was cancelled.' })).toBeInTheDocument()
    expect(screen.getByText('You haven’t been charged. You can subscribe any time from Your business.')).toBeInTheDocument()
    expect(db.pms.status).toBe('NONE')
  })

  it('says it is still confirming when the payment takes longer than usual', async () => {
    authorizeMockApi()
    render(
      <AppStateProvider>
        <MemoryRouter>
          <PmsReturnPanel outcome="success" intervalMs={5} attempts={2} />
        </MemoryRouter>
      </AppStateProvider>,
    )
    expect(screen.getByRole('heading', { name: 'Confirming your payment…' })).toBeInTheDocument()
    expect(await screen.findByRole('heading', { name: 'Still confirming your payment.' })).toBeInTheDocument()
    expect(screen.getByText(/Please don’t pay again/)).toBeInTheDocument()
    expect(screen.getByRole('link', { name: 'Back to Your business' })).toHaveAttribute('href', '/profile')
  })
})
