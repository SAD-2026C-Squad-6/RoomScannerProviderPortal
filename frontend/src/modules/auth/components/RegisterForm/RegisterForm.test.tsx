import { render, screen, waitFor } from '@testing-library/react'
import userEvent from '@testing-library/user-event'
import { MemoryRouter } from 'react-router-dom'

import { AppStateProvider } from '@/state'
import { mockServer, setupMockApi } from '@/test/mockApi'

import { RegisterForm } from './RegisterForm'

setupMockApi()

function renderForm(onRegistered = vi.fn()) {
  render(
    <AppStateProvider>
      <MemoryRouter>
        <RegisterForm onRegistered={onRegistered} />
      </MemoryRouter>
    </AppStateProvider>,
  )
  return onRegistered
}

async function fillIn({ email = 'hello@sunrise.vn', phone = '0912 345 678' } = {}) {
  await userEvent.type(screen.getByLabelText('Business name'), 'Sunrise Homestay')
  await userEvent.type(screen.getByRole('combobox', { name: 'Country of residence' }), 'viet')
  await userEvent.click(await screen.findByRole('option', { name: /Vietnam/ }))
  await userEvent.type(screen.getByRole('textbox', { name: 'Phone number' }), phone)
  await userEvent.type(screen.getByLabelText('Business address'), '12 Tran Hung Dao, Da Lat')
  await userEvent.type(screen.getByLabelText('Business email'), email)
  await userEvent.type(screen.getByLabelText('Password'), 'Sunrise#2026')
  await userEvent.type(screen.getByLabelText('Repeat password'), 'Sunrise#2026')
}

describe('RegisterForm', () => {
  it('sends exactly the fields Account expects (PP-REG-S01, M03)', async () => {
    let sent: unknown
    mockServer.events.on('request:start', async ({ request }) => {
      if (request.url.endsWith('/auth/form-register')) sent = await request.clone().json()
    })
    const onRegistered = renderForm()
    await fillIn()
    await userEvent.click(screen.getByRole('button', { name: 'Create account' }))
    await waitFor(() => expect(onRegistered).toHaveBeenCalledWith('hello@sunrise.vn'))
    expect(sent).toEqual({
      email: 'hello@sunrise.vn',
      phoneDialCode: '+84',
      phoneNumber: '0912345678',
      country: 'VN',
      companyName: 'Sunrise Homestay',
      address: '12 Tran Hung Dao, Da Lat',
      password: 'Sunrise#2026',
      repeatPassword: 'Sunrise#2026',
    })
    mockServer.events.removeAllListeners()
  })

  it('checks every field before sending (PP-REG-M01–M03)', async () => {
    const onRegistered = renderForm()
    await userEvent.type(screen.getByLabelText('Business email'), 'first.last@b.vn')
    await userEvent.type(screen.getByLabelText('Password'), 'short')
    await userEvent.click(screen.getByRole('button', { name: 'Create account' }))
    expect(screen.getByRole('alert')).toHaveTextContent('Fix 7 fields to create your account.')
    expect(screen.getByLabelText('Business email')).toHaveAccessibleDescription(/only letters, numbers, - and _ before the @/)
    expect(screen.getByLabelText('Password')).toHaveAccessibleDescription(/The password needs every rule below/)
    expect(screen.getByRole('textbox', { name: 'Phone number' })).toHaveAccessibleDescription('Choose a country code.')
    expect(screen.getByLabelText('Business name')).toHaveFocus()
    expect(onRegistered).not.toHaveBeenCalled()
  })

  it('ticks password rules as they are met', async () => {
    renderForm()
    const rules = screen.getByRole('list', { name: 'Password rules' })
    await userEvent.type(screen.getByLabelText('Password'), 'abcdefgh')
    expect(rules).toHaveTextContent('At least 8 characters, done')
    expect(rules).toHaveTextContent('One capital letter, not yet')
  })

  it('shows a taken email on its field, with sign-in (PP-REG-S02)', async () => {
    const onRegistered = renderForm()
    await fillIn({ email: 'taken@sunrise.vn' })
    await userEvent.click(screen.getByRole('button', { name: 'Create account' }))
    expect(await screen.findByRole('link', { name: 'Sign in instead' })).toHaveAttribute('href', '/login')
    expect(screen.getByLabelText('Business email')).toHaveAccessibleDescription(/An account with this email already exists/)
    expect(onRegistered).not.toHaveBeenCalled()
  })

  it('shows a taken phone number and a taken email together', async () => {
    renderForm()
    await fillIn({ email: 'taken@sunrise.vn', phone: '999 000 111' })
    await userEvent.click(screen.getByRole('button', { name: 'Create account' }))
    expect(await screen.findByRole('link', { name: 'Sign in instead' })).toBeInTheDocument()
    expect(screen.getByRole('textbox', { name: 'Phone number' })).toHaveAccessibleDescription(/Another account already uses this phone number/)
  })

  it('keeps the country of residence apart from the phone code (PP-REG-S04)', async () => {
    renderForm()
    await userEvent.type(screen.getByRole('combobox', { name: 'Country code' }), '+61')
    await userEvent.click(await screen.findByRole('option', { name: /Australia/ }))
    await userEvent.type(screen.getByRole('combobox', { name: 'Country of residence' }), 'viet')
    await userEvent.click(await screen.findByRole('option', { name: /Vietnam/ }))
    expect(screen.getByRole('combobox', { name: 'Country code' })).toHaveValue('+61')
  })
})
