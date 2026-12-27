import { endpoints } from '@/config/endpoints'
import { db } from '@/mocks'
import type { ProfileDto } from '@/shared/contract'
import { FormRejection } from '@/shared/errors'
import { authorizeMockApi, http, HttpResponse, mockServer, setupMockApi } from '@/test/mockApi'

import { LogoRejection, ProfileConflict } from '../errors'
import type { ProfileChanges } from '../types'
import { profileService } from './profileService'

setupMockApi()
beforeEach(authorizeMockApi)

const changes: ProfileChanges = { companyName: 'Sunrise Homestay', phone: { dialCode: '+84', number: '912345678' }, address: '12 Tran Hung Dao, Da Lat', country: 'VN', category: 'Homestay' }

describe('profileService', () => {
  it('reads the profile in the app’s own words', async () => {
    expect(await profileService.getProfile()).toEqual({
      id: db.profile.id,
      email: 'owner@sunrisehomestay.vn',
      companyName: 'Sunrise Homestay',
      phone: { dialCode: '+84', number: '912345678' },
      address: '12 Tran Hung Dao, Da Lat',
      country: 'VN',
      category: 'Homestay',
      logoUrl: null,
      signInMethod: 'password',
      version: 1,
    })
  })

  it.each([
    ['RESORT', 'Resort'],
    ['HOTEL', 'Hotel'],
    ['MOTEL_HOSTEL', 'Motel/Hostel'],
    ['HOMESTAY', 'Homestay'],
    [null, null],
  ] as const)('reads Account’s provider type %s as %s', async (providerType, category) => {
    // As the real Account Service answers.
    const reply: ProfileDto = {
      id: '00000000-0000-0000-0000-000000000001',
      email: 'host@example.com',
      phoneDialCode: '+61',
      phoneNumber: '412345678',
      country: 'AU',
      companyName: 'Harbour Stay',
      address: '1 Test Street, Sydney',
      providerType,
      logoUrl: null,
      authProvider: 'GOOGLE',
      version: 3,
    }
    mockServer.use(http.get(endpoints.account.me, () => HttpResponse.json(reply)))
    expect(await profileService.getProfile()).toMatchObject({ category, country: 'AU', phone: { dialCode: '+61', number: '412345678' }, signInMethod: 'google', version: 3 })
  })

  it('saves with the version it read and returns what Account stored (PP-PROFILE-U01)', async () => {
    const sent: unknown[] = []
    mockServer.events.on('request:start', async ({ request }) => {
      if (request.method === 'PATCH') sent.push(await request.clone().json())
    })
    const saved = await profileService.updateProfile({ ...changes, country: 'TH', category: 'Motel/Hostel' }, 1)
    mockServer.events.removeAllListeners()
    // Account ignores names it doesn't know, so every one has to be right.
    expect(sent).toEqual([
      {
        version: 1,
        phoneDialCode: '+84',
        phoneNumber: '912345678',
        country: 'TH',
        companyName: 'Sunrise Homestay',
        address: '12 Tran Hung Dao, Da Lat',
        providerType: 'MOTEL_HOSTEL',
      },
    ])
    expect(saved).toMatchObject({ country: 'TH', category: 'Motel/Hostel', version: 2 })
    expect(db.profile).toMatchObject({ country: 'TH', providerType: 'MOTEL_HOSTEL' })
  })

  it('turns a stale version into a ProfileConflict, and field errors into the form’s field names', async () => {
    expect(await profileService.updateProfile(changes, 7).catch((error: unknown) => error)).toBeInstanceOf(ProfileConflict)
    const rejected = await profileService.updateProfile({ ...changes, phone: { dialCode: '+84', number: '' }, country: '' }, 1).catch((error: unknown) => error)
    expect(rejected).toBeInstanceOf(FormRejection)
    expect((rejected as FormRejection).fields).toEqual({ phoneNumber: 'Required', country: 'Required' })
  })

  it('tells a phone number that is taken apart from a stale version, though both are a 409', async () => {
    const rejected = await profileService.updateProfile({ ...changes, phone: { dialCode: '+84', number: '999000111' } }, 1).catch((error: unknown) => error)
    expect(rejected).toBeInstanceOf(FormRejection)
    expect((rejected as FormRejection).fields).toEqual({ phoneNumber: 'Another account already uses this phone number.' })
  })

  it('shows an unknown dial code under the phone number', async () => {
    const errors = { phoneDialCode: { code: 'UNKNOWN_VALUE', message: 'Unknown dialing code' } }
    mockServer.use(http.patch(endpoints.account.me, () => HttpResponse.json({ status: 400, errors }, { status: 400 })))
    const rejected = await profileService.updateProfile(changes, 1).catch((error: unknown) => error)
    expect((rejected as FormRejection).fields).toEqual({ phoneNumber: 'Unknown dialing code' })
  })

  it('uploads a logo and names why one is refused (PP-PROFILE-M01)', async () => {
    const saved = await profileService.uploadLogo(new File([new Uint8Array(10)], 'logo.png', { type: 'image/png' }))
    expect(saved.logoUrl).toBeTruthy()
    const wrongType = await profileService.uploadLogo(new File(['GIF89a'], 'logo.gif', { type: 'image/gif' })).catch((error: unknown) => error)
    expect(wrongType).toBeInstanceOf(LogoRejection)
    expect((wrongType as LogoRejection).reason).toBe('type')
    const tooBig = await profileService.uploadLogo(new File([new Uint8Array(5 * 1024 * 1024 + 1)], 'big.png', { type: 'image/png' })).catch((error: unknown) => error)
    expect((tooBig as LogoRejection).reason).toBe('size')
  })
})
