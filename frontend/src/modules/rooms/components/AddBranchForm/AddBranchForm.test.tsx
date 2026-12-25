import { render, screen, waitFor } from '@testing-library/react'
import userEvent from '@testing-library/user-event'

import { authorizeMockApi, http, HttpResponse, mockServer, setupMockApi } from '@/test/mockApi'

import type { Branch, City } from '../../types'
import { AddBranchForm } from './AddBranchForm'

setupMockApi()
beforeEach(authorizeMockApi)

const cities: City[] = [
  { id: 'VN-DL', name: 'Da Lat', country: 'VN', timeZone: 'Asia/Ho_Chi_Minh' },
  { id: 'AU-MEL', name: 'Melbourne', country: 'AU', timeZone: 'Australia/Melbourne' },
]
const existing: Branch[] = [
  { id: 'b-dalat', name: 'Sunrise Da Lat', address: '1 Lake Rd', cityId: 'VN-DL', cityName: 'Da Lat', country: 'VN', timeZone: 'Asia/Ho_Chi_Minh' },
]

function renderForm(branches = existing) {
  const onAdded = vi.fn()
  render(<AddBranchForm branches={branches} cities={cities} onAdded={onAdded} onClose={() => {}} />)
  return onAdded
}

async function pickCity(name: string) {
  await userEvent.type(screen.getByRole('combobox', { name: 'City' }), name.slice(0, 3))
  await userEvent.click(await screen.findByRole('option', { name: new RegExp(name) }))
}

describe('AddBranchForm', () => {
  it('adds a branch in a sub-region city (PP-ROOM-S01)', async () => {
    let sent: unknown
    mockServer.events.on('request:start', async ({ request }) => {
      if (request.method === 'POST' && request.url.endsWith('/catalogue/branches')) sent = await request.clone().json()
    })
    const onAdded = renderForm()
    await userEvent.type(screen.getByLabelText('Branch name'), 'Sunrise Melbourne')
    await pickCity('Melbourne')
    await userEvent.type(screen.getByLabelText('Street address'), '5 Collins St')
    await userEvent.click(screen.getByRole('button', { name: 'Save branch' }))
    await waitFor(() => expect(onAdded).toHaveBeenCalledWith(expect.objectContaining({ name: 'Sunrise Melbourne', cityName: 'Melbourne', country: 'AU' })))
    expect(sent).toEqual({ name: 'Sunrise Melbourne', address: '5 Collins St', cityId: 'AU-MEL' })
    mockServer.events.removeAllListeners()
  })

  it('offers only the sub-region cities', async () => {
    renderForm()
    await userEvent.type(screen.getByRole('combobox', { name: 'City' }), 'Paris')
    expect(screen.getByText('Branches can be in these cities only.')).toBeInTheDocument()
  })

  it('checks the fields before sending', async () => {
    const onAdded = renderForm()
    await userEvent.type(screen.getByLabelText('Branch name'), 'sunrise da lat')
    await userEvent.click(screen.getByRole('button', { name: 'Save branch' }))
    expect(screen.getByRole('alert')).toHaveTextContent('Fix 3 fields to save the branch.')
    expect(screen.getByLabelText('Branch name')).toHaveAccessibleDescription('You already have a branch with this name.')
    expect(screen.getByRole('combobox', { name: 'City' })).toHaveAccessibleDescription('Choose the city the branch is in.')
    expect(screen.getByLabelText('Street address')).toHaveAccessibleDescription('Enter the street address guests arrive at.')
    expect(onAdded).not.toHaveBeenCalled()
  })

  it('shows the server’s refusal on the field it names', async () => {
    mockServer.use(
      http.post('/api/v1/catalogue/branches', () =>
        HttpResponse.json({ code: 'INVALID_REQUEST', message: 'Bad', details: [{ field: 'cityId', issue: 'This city is outside your sub-region.' }] }, { status: 400 }),
      ),
    )
    renderForm([])
    expect(screen.getByRole('heading', { name: 'Add your first branch' })).toBeInTheDocument()
    await userEvent.type(screen.getByLabelText('Branch name'), 'Sunrise Melbourne')
    await pickCity('Melbourne')
    await userEvent.type(screen.getByLabelText('Street address'), '5 Collins St')
    await userEvent.click(screen.getByRole('button', { name: 'Save branch' }))
    await waitFor(() => expect(screen.getByRole('combobox', { name: 'City' })).toHaveAccessibleDescription('This city is outside your sub-region.'))
  })
})
