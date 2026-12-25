import { render, screen, waitFor } from '@testing-library/react'
import userEvent from '@testing-library/user-event'

import { authorizeMockApi, mockServer, setupMockApi } from '@/test/mockApi'

import type { Branch, CatalogueReference } from '../../types'
import { AddRoomForm } from './AddRoomForm'

setupMockApi()
beforeEach(authorizeMockApi)

const branches: Branch[] = [
  { id: 'b-dalat', name: 'Sunrise Da Lat', address: '1 Lake Rd', cityId: 'VN-DL', cityName: 'Da Lat', country: 'VN', timeZone: 'Asia/Ho_Chi_Minh' },
  { id: 'b-hoian', name: 'Sunrise Hoi An', address: '2 River Rd', cityId: 'VN-HA', cityName: 'Hoi An', country: 'VN', timeZone: 'Asia/Ho_Chi_Minh' },
]
const reference: CatalogueReference = {
  cities: [],
  providerCategories: ['Homestay'],
  roomTypes: ['BUNK', 'SINGLE_TWIN', 'DOUBLE'],
  amenities: [
    { code: 'FREE_WIFI', label: 'Free wifi' },
    { code: 'KITCHEN', label: 'Kitchen' },
    { code: 'WASHING_MACHINE', label: 'Washing machine' },
    { code: 'PETS_ALLOWED', label: 'Pets allowed' },
  ],
}

function renderForm() {
  const onSaved = vi.fn()
  render(<AddRoomForm branches={branches} branchId="b-dalat" reference={reference} onSaved={onSaved} onClose={() => {}} />)
  return onSaved
}

describe('AddRoomForm', () => {
  it('sends the room with its price in minor units and units for Booking (PP-ROOM-S02, S06)', async () => {
    let sent: unknown
    let url = ''
    mockServer.events.on('request:start', async ({ request }) => {
      if (request.method === 'POST' && request.url.includes('/rooms')) {
        url = request.url
        sent = await request.clone().json()
      }
    })
    const onSaved = renderForm()
    await userEvent.type(screen.getByLabelText('Room name'), 'Lake Twin')
    await userEvent.click(screen.getByRole('button', { name: /Room type/ }))
    await userEvent.click(await screen.findByRole('option', { name: 'Single/twin bed' }))
    await userEvent.type(screen.getByLabelText('Price a night (USD)'), '155.5')
    await userEvent.clear(screen.getByLabelText('Units'))
    await userEvent.type(screen.getByLabelText('Units'), '6')
    await userEvent.click(screen.getByRole('button', { name: 'Kitchen' }))
    await userEvent.click(screen.getByRole('button', { name: 'Pets allowed' }))
    await userEvent.click(screen.getByRole('button', { name: 'Save room' }))
    await waitFor(() => expect(onSaved).toHaveBeenCalledWith(expect.objectContaining({ name: 'Lake Twin', status: 'setting-up' }), []))
    expect(url).toMatch(/\/branches\/b-dalat\/rooms$/)
    expect(sent).toEqual({
      name: 'Lake Twin',
      roomType: 'SINGLE_TWIN',
      capacity: 2,
      amenities: ['KITCHEN', 'PETS_ALLOWED'],
      sellable: { nightlyRate: { amount: 15550, currency: 'USD' }, baseQuantity: 6 },
    })
    mockServer.events.removeAllListeners()
  })

  it('checks name, guests, price and units before sending', async () => {
    const onSaved = renderForm()
    await userEvent.clear(screen.getByLabelText('Guests it sleeps'))
    await userEvent.type(screen.getByLabelText('Guests it sleeps'), '25')
    await userEvent.type(screen.getByLabelText('Price a night (USD)'), '0.5')
    await userEvent.clear(screen.getByLabelText('Units'))
    await userEvent.click(screen.getByRole('button', { name: 'Save room' }))
    expect(screen.getByRole('alert')).toHaveTextContent('Fix 4 fields to save the room.')
    expect(screen.getByLabelText('Room name')).toHaveAccessibleDescription('Give the room a name.')
    expect(screen.getByLabelText('Guests it sleeps')).toHaveAccessibleDescription('1 to 20 guests.')
    expect(screen.getByLabelText('Price a night (USD)')).toHaveAccessibleDescription('From $1 to $10,000.')
    expect(screen.getByLabelText('Units')).toHaveAccessibleDescription(/1 to 50\./)
    expect(onSaved).not.toHaveBeenCalled()
  })

  it('keeps picked photos to add once the room is on sale (PP-ROOM-S05)', async () => {
    const onSaved = renderForm()
    URL.createObjectURL = vi.fn(() => 'blob:preview')
    URL.revokeObjectURL = vi.fn()
    const photo = new File(['x'], 'front.jpg', { type: 'image/jpeg' })
    const tooBig = new File([new Uint8Array(6 * 1024 * 1024)], 'huge.png', { type: 'image/png' })
    await userEvent.upload(screen.getByLabelText(/Add photos/), [photo, tooBig])
    expect(screen.getByText(/huge\.png/)).toBeInTheDocument()
    await userEvent.type(screen.getByLabelText('Room name'), 'Lake Twin')
    await userEvent.type(screen.getByLabelText('Price a night (USD)'), '40')
    await userEvent.click(screen.getByRole('button', { name: 'Save room' }))
    await waitFor(() => expect(onSaved).toHaveBeenCalledWith(expect.anything(), [photo]))
  })
})
