import { render, screen, waitFor, within } from '@testing-library/react'
import userEvent from '@testing-library/user-event'
import { createMemoryRouter, RouterProvider } from 'react-router-dom'

import { routes } from '@/app/routes'
import { endpoints } from '@/config/endpoints'
import { db } from '@/mocks'
import { AppStateProvider } from '@/state'
import { http, HttpResponse, mockServer, setupMockApi, signInForNextRender } from '@/test/mockApi'

setupMockApi()

function renderProfile() {
  signInForNextRender()
  const router = createMemoryRouter(routes, { initialEntries: ['/profile'] })
  render(
    <AppStateProvider>
      <RouterProvider router={router} />
    </AppStateProvider>,
  )
  return router
}

const detailsForm = () => screen.findByRole('form', { name: 'Business details' })
const headerPicture = () => screen.getByRole('link', { name: 'Sunrise Homestay, Your business' }).querySelector('img')
const png = (name = 'logo.png', size = 1024) => new File([new Uint8Array(size)], name, { type: 'image/png' })

describe('ProfilePage', () => {
  it('shows the business details as Account holds them', async () => {
    renderProfile()
    const form = await detailsForm()
    expect(within(form).getByRole('radio', { name: 'Homestay' })).toBeChecked()
    expect(within(form).getByRole('textbox', { name: 'Business name' })).toHaveValue('Sunrise Homestay')
    expect(within(form).getByRole('textbox', { name: 'Business address' })).toHaveValue('12 Tran Hung Dao, Da Lat')
    expect(within(form).getByRole('combobox', { name: 'Country of residence' })).toHaveValue('Vietnam')
    expect(within(form).getByRole('combobox', { name: 'Country code' })).toHaveValue('+84')
    expect(within(form).getByRole('textbox', { name: 'Phone number' })).toHaveValue('912345678')
    expect(within(form).getByRole('textbox', { name: 'Sign-in email' })).toHaveAttribute('readonly')
    expect(screen.getByRole('heading', { name: 'Signed in as owner@sunrisehomestay.vn' })).toBeInTheDocument()
  })

  it('leaves the type of place open until the host has chosen one', async () => {
    db.profile = { ...db.profile, providerType: null }
    renderProfile()
    const form = await detailsForm()
    for (const option of within(form).getAllByRole('radio')) expect(option).not.toBeChecked()
  })

  it('saves changes, shows what was stored and renames the header (PP-PROFILE-U01)', async () => {
    renderProfile()
    const form = await detailsForm()
    const name = within(form).getByRole('textbox', { name: 'Business name' })
    await userEvent.clear(name)
    await userEvent.type(name, 'Sunrise Garden Homestay')
    await userEvent.click(within(form).getByRole('radio', { name: 'Hotel' }))
    await userEvent.click(within(form).getByRole('button', { name: 'Save changes' }))
    expect(await screen.findByText('Saved. This is what your account holds now.')).toBeInTheDocument()
    expect(db.profile).toMatchObject({ companyName: 'Sunrise Garden Homestay', providerType: 'HOTEL', version: 2 })
    expect(within(await detailsForm()).getByRole('textbox', { name: 'Business name' })).toHaveValue('Sunrise Garden Homestay')
    expect(await screen.findByRole('link', { name: 'Sunrise Garden Homestay, Your business' })).toBeInTheDocument()
  })

  it('checks required details before sending anything', async () => {
    const patches = vi.fn()
    mockServer.events.on('request:start', ({ request }) => {
      if (request.method === 'PATCH') patches()
    })
    renderProfile()
    const form = await detailsForm()
    await userEvent.clear(within(form).getByRole('textbox', { name: 'Business name' }))
    await userEvent.click(within(form).getByRole('button', { name: 'Save changes' }))
    expect(await within(form).findByText('Enter your business name.')).toBeInTheDocument()
    expect(patches).not.toHaveBeenCalled()
    mockServer.events.removeAllListeners()
  })

  it('asks before moving the account to a new country (PP-PROFILE-U02)', async () => {
    renderProfile()
    const form = await detailsForm()
    const country = within(form).getByRole('combobox', { name: 'Country of residence' })
    await userEvent.clear(country)
    await userEvent.type(country, 'thai')
    await userEvent.click(await screen.findByRole('option', { name: /Thailand/ }))
    await userEvent.click(within(form).getByRole('button', { name: 'Save changes' }))
    expect(within(form).getByText('Changing your country of residence moves your account record. You’ll stay signed in.')).toBeInTheDocument()
    expect(db.profile.country).toBe('VN')
    await userEvent.click(within(form).getByRole('button', { name: 'Save and move' }))
    expect(await screen.findByText('Saved. This is what your account holds now.')).toBeInTheDocument()
    expect(db.profile.country).toBe('TH')
  })

  it('says when another account already has the phone number, and keeps what was typed', async () => {
    renderProfile()
    await userEvent.click(within(await detailsForm()).getByRole('button', { name: 'Save changes' }))
    expect(await screen.findByText('Saved. This is what your account holds now.')).toBeInTheDocument()

    const form = await detailsForm()
    const phone = within(form).getByRole('textbox', { name: 'Phone number' })
    await userEvent.clear(phone)
    await userEvent.type(phone, '999 000 111')
    await userEvent.click(within(form).getByRole('button', { name: 'Save changes' }))
    expect(await within(form).findByText('Another account already uses this phone number.')).toBeInTheDocument()
    expect(phone).toHaveValue('999 000 111')
    // The last save's message is gone: this one was refused.
    expect(screen.queryByText('Saved. This is what your account holds now.')).not.toBeInTheDocument()
    expect(screen.queryByText('This profile changed elsewhere. Reload to see the latest.')).not.toBeInTheDocument()
    expect(db.profile.phoneNumber).toBe('912345678')
  })

  it('offers a reload when the profile changed elsewhere', async () => {
    renderProfile()
    const form = await detailsForm()
    db.profile = { ...db.profile, companyName: 'Sunrise Homestay Da Lat', version: db.profile.version + 1 }
    await userEvent.type(within(form).getByRole('textbox', { name: 'Business address' }), ', Lam Dong')
    await userEvent.click(within(form).getByRole('button', { name: 'Save changes' }))
    expect(await screen.findByText('This profile changed elsewhere. Reload to see the latest.')).toBeInTheDocument()
    await userEvent.click(screen.getByRole('button', { name: 'Reload' }))
    await waitFor(async () => expect(within(await detailsForm()).getByRole('textbox', { name: 'Business name' })).toHaveValue('Sunrise Homestay Da Lat'))
    expect(screen.queryByText('This profile changed elsewhere. Reload to see the latest.')).not.toBeInTheDocument()
  })

  it('previews a logo before uploading it (PP-PROFILE-M01)', async () => {
    renderProfile()
    await detailsForm()
    const logo = screen.getByRole('region', { name: 'Logo' })
    await userEvent.upload(within(logo).getByLabelText('Choose a logo'), png())
    expect(within(logo).getByRole('img', { name: 'Preview of your new logo' })).toBeInTheDocument()
    await userEvent.click(within(logo).getByRole('button', { name: 'Upload logo' }))
    expect(await within(logo).findByText('Logo saved. Guests see it beside your listings.')).toBeInTheDocument()
    expect(within(logo).getByRole('img', { name: 'Sunrise Homestay logo' })).toBeInTheDocument()
    expect(db.profile.logoUrl).not.toBeNull()
    expect(headerPicture()).toHaveAttribute('src', db.profile.logoUrl)
  })

  it('shows the stored logo in the header after signing in', async () => {
    db.profile = { ...db.profile, logoUrl: 'https://images.example/logo.webp' }
    renderProfile()
    await detailsForm()
    expect(headerPicture()).toHaveAttribute('src', 'https://images.example/logo.webp')
  })

  it('says so when the image is damaged', async () => {
    renderProfile()
    await detailsForm()
    const logo = screen.getByRole('region', { name: 'Logo' })
    await userEvent.upload(within(logo).getByLabelText('Choose a logo'), png('damaged.png'))
    await userEvent.click(within(logo).getByRole('button', { name: 'Upload logo' }))
    expect(await within(logo).findByText('damaged.png is damaged or incomplete. Choose another file.')).toBeInTheDocument()
    expect(headerPicture()).toBeNull()
  })

  it('turns away a logo that is too big before uploading, and one the server refuses', async () => {
    renderProfile()
    await detailsForm()
    const logo = screen.getByRole('region', { name: 'Logo' })
    await userEvent.upload(within(logo).getByLabelText('Choose a logo'), png('huge.png', 6 * 1024 * 1024))
    expect(within(logo).getByText(/huge\.png/)).toBeInTheDocument()
    expect(within(logo).queryByRole('button', { name: 'Upload logo' })).not.toBeInTheDocument()

    mockServer.use(http.put(endpoints.account.logo, () => HttpResponse.json({ code: 'UNSUPPORTED_MEDIA_TYPE', message: 'Use a JPEG or PNG.' }, { status: 415 }), { once: true }))
    await userEvent.upload(within(logo).getByLabelText('Choose a logo'), png('odd.png'))
    await userEvent.click(within(logo).getByRole('button', { name: 'Upload logo' }))
    expect(await within(logo).findByText('odd.png isn’t a JPEG or PNG.')).toBeInTheDocument()
    expect(db.profile.logoUrl).toBeNull()
  })

  it('signs out from the profile', async () => {
    const router = renderProfile()
    await detailsForm()
    const signedIn = screen.getByRole('region', { name: 'Signed in as owner@sunrisehomestay.vn' })
    await userEvent.click(within(signedIn).getByRole('button', { name: 'Sign out' }))
    await waitFor(() => expect(router.state.location.pathname).toBe('/login'))
  })

  it('stays signed in and says so when signing out fails, then signs out on another try', async () => {
    mockServer.use(http.post(endpoints.auth.logout, () => HttpResponse.json({ detail: 'Sign-out is temporarily unavailable.' }, { status: 503 })))
    const router = renderProfile()
    await detailsForm()
    const signedIn = screen.getByRole('region', { name: 'Signed in as owner@sunrisehomestay.vn' })
    await userEvent.click(within(signedIn).getByRole('button', { name: 'Sign out' }))
    expect(await within(signedIn).findByText('Couldn’t sign you out. Try again.', {}, { timeout: 5000 })).toBeInTheDocument()
    expect(router.state.location.pathname).toBe('/profile')

    mockServer.resetHandlers()
    await userEvent.click(within(signedIn).getByRole('button', { name: 'Sign out' }))
    await waitFor(() => expect(router.state.location.pathname).toBe('/login'))
  })

  it('says it in the phone menu too', async () => {
    mockServer.use(http.post(endpoints.auth.logout, () => HttpResponse.json({ detail: 'Sign-out is temporarily unavailable.' }, { status: 503 })))
    const router = renderProfile()
    await detailsForm()
    await userEvent.click(screen.getByRole('button', { name: 'More' }))
    const menu = await screen.findByRole('dialog', { name: 'More' })
    await userEvent.click(within(menu).getByRole('button', { name: 'Sign out' }))
    expect(await within(menu).findByText('Couldn’t sign you out. Try again.', {}, { timeout: 5000 })).toBeInTheDocument()
    expect(router.state.location.pathname).toBe('/profile')
  })
})
