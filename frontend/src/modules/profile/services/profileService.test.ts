import { db } from '@/mocks'
import { FormRejection } from '@/shared/errors'
import { authorizeMockApi, setupMockApi } from '@/test/mockApi'

import { LogoRejection, ProfileConflict } from '../errors'
import type { ProfileChanges } from '../types'
import { profileService } from './profileService'

setupMockApi()
beforeEach(authorizeMockApi)

const changes: ProfileChanges = { companyName: 'Sunrise Homestay', phone: '+84912345678', address: '12 Tran Hung Dao, Da Lat', country: 'VN', category: 'Homestay' }

describe('profileService', () => {
  it('reads the profile in the app’s own words', async () => {
    expect(await profileService.getProfile()).toEqual({
      id: db.profile.id,
      email: 'owner@sunrisehomestay.vn',
      companyName: 'Sunrise Homestay',
      phone: '+84912345678',
      address: '12 Tran Hung Dao, Da Lat',
      country: 'VN',
      category: 'Homestay',
      logoUrl: null,
      signInMethod: 'password',
      version: 1,
    })
  })

  it('saves with the version it read and returns what Account stored (PP-PROFILE-U01)', async () => {
    const saved = await profileService.updateProfile({ ...changes, country: 'TH', category: 'Hotel' }, 1)
    expect(saved).toMatchObject({ country: 'TH', category: 'Hotel', version: 2 })
    expect(db.profile).toMatchObject({ countryOfResidence: 'TH', providerCategory: 'Hotel' })
  })

  it('turns a stale version into a ProfileConflict, and field errors into the form’s field names', async () => {
    expect(await profileService.updateProfile(changes, 7).catch((error: unknown) => error)).toBeInstanceOf(ProfileConflict)
    const rejected = await profileService.updateProfile({ ...changes, phone: ' ', country: '' }, 1).catch((error: unknown) => error)
    expect(rejected).toBeInstanceOf(FormRejection)
    expect((rejected as FormRejection).fields).toEqual({ phoneNumber: 'Required.', country: 'Required.' })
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
