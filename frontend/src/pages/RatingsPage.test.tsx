import { render, screen, waitFor, within } from '@testing-library/react'
import userEvent from '@testing-library/user-event'
import { MemoryRouter } from 'react-router-dom'

import { endpoints } from '@/config/endpoints'
import { authorizeMockApi, http, HttpResponse, mockServer, setupMockApi } from '@/test/mockApi'

import RatingsPage from './RatingsPage'

setupMockApi()
beforeEach(authorizeMockApi)

function renderPage() {
  render(
    <MemoryRouter>
      <RatingsPage />
    </MemoryRouter>,
  )
}

const unavailableOnce = () =>
  mockServer.use(http.get(endpoints.ratings, () => HttpResponse.json({ code: 'RATINGS_UNAVAILABLE', message: 'Ratings are unavailable right now.' }, { status: 503 }), { once: true }))

describe('RatingsPage', () => {
  it('says it is asking the customer site, then shows the overall score and each topic (PP-RATING-S01)', async () => {
    renderPage()
    expect(screen.getByRole('status')).toHaveTextContent('Requesting the latest statistics from the customer site…')
    const scores = await screen.findByRole('complementary')
    expect(scores).toHaveTextContent('4.6out of 5 from 128 reviews')
    const topics = within(scores).getByRole('list')
    expect(within(topics).getAllByRole('listitem').map((item) => item.textContent)).toEqual(['Friendliness4.8', 'Service4.5', 'Room4.3'])
    expect(scores).toHaveTextContent(/Received at \d\d:\d\d/)
  })

  it('shows what guests picked for a topic, with the counts and percents as sent (PP-RATING-M01)', async () => {
    renderPage()
    await userEvent.click(await screen.findByRole('tab', { name: 'Friendliness' }))
    const panel = screen.getByRole('tabpanel')
    expect(within(panel).getByRole('region', { name: 'From 4 and 5 star reviews' })).toHaveTextContent('Warm welcome90 · 76.3%')
    expect(within(panel).getByRole('region', { name: 'From 3 star reviews' })).toHaveTextContent('Staff speak English22 · 18.6%')
    expect(within(panel).getByRole('region', { name: 'From 1 and 2 star reviews' })).toHaveTextContent('Unfriendly staff6 · 5.1%')
    expect(panel).toHaveTextContent('Percent is of all friendliness reviews, including guests who picked nothing.')
  })

  it('lists comments with their stars and loads the rest on request', async () => {
    renderPage()
    const list = await screen.findByRole('list', { name: 'Comments' })
    const first = within(list).getAllByRole('listitem')[0]!
    expect(within(first).getByRole('img', { name: '4 out of 5 stars' })).toBeInTheDocument()
    expect(first).toHaveTextContent('Good location, five minutes from the beach.')
    await userEvent.click(screen.getByRole('button', { name: 'Show more comments' }))
    await waitFor(() => expect(within(list).getAllByRole('listitem')).toHaveLength(40))
    await userEvent.click(screen.getByRole('button', { name: 'Show more comments' }))
    expect(await screen.findByText('That’s every comment.')).toBeInTheDocument()
    expect(within(list).getAllByRole('listitem')).toHaveLength(46)
  })

  it('says ratings are unavailable when Customer Portal doesn’t answer, and asks again on request (PP-RATING-U02)', async () => {
    unavailableOnce()
    renderPage()
    expect(await screen.findByText('Ratings are unavailable right now.')).toBeInTheDocument()
    await userEvent.click(screen.getByRole('button', { name: 'Request again' }))
    expect(await screen.findByRole('complementary')).toHaveTextContent('4.6')
  })

  it('keeps the last figures when a refresh fails', async () => {
    renderPage()
    await screen.findByRole('complementary')
    unavailableOnce()
    await userEvent.click(screen.getByRole('button', { name: 'Refresh' }))
    expect(await screen.findByRole('alert')).toHaveTextContent('Ratings are unavailable right now. These are the figures received earlier.')
    expect(screen.getByRole('complementary')).toHaveTextContent('4.6out of 5 from 128 reviews')
  })
})
