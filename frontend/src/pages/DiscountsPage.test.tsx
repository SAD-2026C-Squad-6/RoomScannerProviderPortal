import { render, screen, waitFor, within } from '@testing-library/react'
import userEvent from '@testing-library/user-event'
import { MemoryRouter } from 'react-router-dom'

import { db } from '@/mocks'
import { authorizeMockApi, setupMockApi } from '@/test/mockApi'

import DiscountsPage from './DiscountsPage'

setupMockApi()
beforeEach(authorizeMockApi)

function renderPage() {
  render(
    <MemoryRouter>
      <DiscountsPage />
    </MemoryRouter>,
  )
}

const activeRows = async () => within(await screen.findByRole('list', { name: 'Active packages' })).getAllByRole('listitem')
const roomRow = async (name: string) =>
  within(await screen.findByRole('list', { name: 'Rooms and their packages' }))
    .getAllByRole('listitem')
    .find((row) => row.textContent?.startsWith(name))!

describe('DiscountsPage', () => {
  it('lists Premium packages with their rooms, and the cancelled ones (PP-DISCOUNT-S01)', async () => {
    renderPage()
    const rows = await activeRows()
    expect(rows.map((row) => row.textContent)).toEqual([
      expect.stringContaining('Winter SaverPremium members only−10%2 rooms'),
      expect.stringContaining('Long StayPremium members only−15%1 room'),
      expect.stringContaining('Weekend EscapePremium members only−7%0 rooms'),
    ])
    expect(screen.getByRole('list', { name: 'Cancelled packages' })).toHaveTextContent('Early Bird −8%')
    const deluxe = await roomRow('Deluxe Double')
    expect(deluxe).toHaveTextContent('$155.56')
    expect(deluxe).toHaveTextContent('$140Premium members')
  })

  it('adds a package after checking its name and percent', async () => {
    renderPage()
    await userEvent.click(await screen.findByRole('button', { name: 'New package' }))
    expect(screen.getByLabelText('Name')).toHaveFocus()
    await userEvent.type(screen.getByLabelText('Name'), 'Winter saver')
    await userEvent.type(screen.getByLabelText('Percent off'), '70')
    await userEvent.click(screen.getByRole('button', { name: 'Add package' }))
    expect(screen.getByLabelText('Name')).toHaveAccessibleDescription('A package with this name already exists.')
    expect(screen.getByLabelText('Percent off')).toHaveAccessibleDescription('A whole number from 1 to 50.')

    await userEvent.clear(screen.getByLabelText('Name'))
    await userEvent.type(screen.getByLabelText('Name'), 'Tet Holiday')
    await userEvent.clear(screen.getByLabelText('Percent off'))
    await userEvent.type(screen.getByLabelText('Percent off'), '12')
    await userEvent.click(screen.getByRole('button', { name: 'Add package' }))
    expect(await screen.findByText('Tet Holiday is ready. Put it on rooms below.')).toBeInTheDocument()
    await waitFor(() => expect(screen.getByRole('button', { name: 'New package' })).toHaveFocus())
    await waitFor(async () => expect((await activeRows())[0]).toHaveTextContent('Tet Holiday'))
    expect(screen.queryByRole('form')).not.toBeInTheDocument()
  })

  it('edits a package; bookings already made keep their price', async () => {
    renderPage()
    await userEvent.click(await screen.findByRole('button', { name: 'Edit Long Stay' }))
    const form = screen.getByRole('form', { name: 'Edit Long Stay' })
    expect(form).toHaveTextContent('Bookings already made keep the price they were made at.')
    await userEvent.clear(within(form).getByLabelText('Percent off'))
    await userEvent.type(within(form).getByLabelText('Percent off'), '20')
    await userEvent.click(within(form).getByRole('button', { name: 'Save changes' }))
    expect(await screen.findByText('Long Stay is saved. New quotes use it; bookings already made keep their price.')).toBeInTheDocument()
    await waitFor(async () => expect((await activeRows())[1]).toHaveTextContent('−20%'))
  })

  it('cancels a package only after asking; its rooms go back to full price', async () => {
    renderPage()
    await userEvent.click(await screen.findByRole('button', { name: 'Cancel Winter Saver' }))
    const question = screen.getByRole('group', { name: 'Cancel Winter Saver?' })
    expect(question).toHaveTextContent('The 2 rooms on it go back to full price. Bookings already made keep their price.')
    await userEvent.click(within(question).getByRole('button', { name: 'Keep it' }))
    expect(db.discounts.find((pkg) => pkg.packageId === 'p-winter')!.status).toBe('ACTIVE')

    await userEvent.click(screen.getByRole('button', { name: 'Cancel Winter Saver' }))
    await userEvent.click(screen.getByRole('button', { name: 'Cancel package' }))
    expect(await screen.findByText('Winter Saver is cancelled. Its rooms are back to full price.')).toBeInTheDocument()
    await waitFor(async () => expect(await activeRows()).toHaveLength(2))
    expect(screen.getByRole('list', { name: 'Cancelled packages' })).toHaveTextContent('Winter Saver −10%')
    await waitFor(async () => expect(await roomRow('Deluxe Double')).toHaveTextContent('Full price$155.56Package for Deluxe DoubleNo discountGuest pays a night$155.56'))
  })

  it('puts one package on a room, replacing the one it had', async () => {
    renderPage()
    const twin = await roomRow('Standard Twin')
    await userEvent.click(within(twin).getByRole('button', { name: /Package for Standard Twin/ }))
    const option = screen.getByRole('option', { name: /Long Stay −15%/ })
    expect(option).toHaveTextContent('$76.50')
    await userEvent.click(option)
    expect(await screen.findByText('Standard Twin is on Long Stay −15%.')).toBeInTheDocument()
    await waitFor(async () => expect(await roomRow('Standard Twin')).toHaveTextContent('$76.50Premium members'))
    expect(db.rooms.find((room) => room.roomId === 'r-twin')!.packageId).toBe('p-longstay')
  })
})
