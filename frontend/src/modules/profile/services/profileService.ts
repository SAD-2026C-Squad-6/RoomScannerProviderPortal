/** Account profile calls: Account's names stay in here. */
import { endpoints, requestPolicies } from '@/config/endpoints'
import type { PatchProfileRequest, ProfileDto, ProviderType } from '@/shared/contract'
import { toFormRejection, type RejectionRules } from '@/shared/errors'
import { ApiErrorCode, http, isApiError } from '@/shared/http'

import { LogoRejection, ProfileConflict } from '../errors'
import type { Profile, ProfileChanges, ProviderCategory } from '../types'

const categoryOf: Record<ProviderType, ProviderCategory> = {
  RESORT: 'Resort',
  HOTEL: 'Hotel',
  MOTEL_HOSTEL: 'Motel/Hostel',
  HOMESTAY: 'Homestay',
}

const typeOf: Record<ProviderCategory, ProviderType> = {
  Resort: 'RESORT',
  Hotel: 'HOTEL',
  'Motel/Hostel': 'MOTEL_HOSTEL',
  Homestay: 'HOMESTAY',
}

function toProfile(dto: ProfileDto): Profile {
  return {
    id: dto.id,
    email: dto.email,
    companyName: dto.companyName,
    phone: { dialCode: dto.phoneDialCode, number: dto.phoneNumber },
    address: dto.address,
    country: dto.country,
    category: dto.providerType && categoryOf[dto.providerType],
    logoUrl: dto.logoUrl,
    signInMethod: dto.authProvider === 'GOOGLE' ? 'google' : 'password',
    version: dto.version,
  }
}

const profileRejections: RejectionRules = {
  /** Wire field → the profile form's field. */
  fieldNames: { phoneDialCode: 'phoneNumber', providerType: 'category' },
  // An outdated version is handled before this, so the only other 409 is a phone number in use.
  codes: { [ApiErrorCode.CONFLICT]: { field: 'phoneNumber', message: 'Another account already uses this phone number.' } },
}

export const profileService = {
  async getProfile(signal?: AbortSignal): Promise<Profile> {
    return toProfile(await http.get<ProfileDto>(endpoints.account.me, { signal }))
  },

  /**
   * Saves the details with the version they were read at; Account stores them at once, moving the
   * record if the country changes (PP-PROFILE-U01, U02). Returns what Account stored.
   */
  async updateProfile(changes: ProfileChanges, version: number): Promise<Profile> {
    const body: PatchProfileRequest = {
      version,
      phoneDialCode: changes.phone.dialCode,
      phoneNumber: changes.phone.number,
      country: changes.country,
      companyName: changes.companyName,
      address: changes.address,
      providerType: typeOf[changes.category],
    }
    try {
      return toProfile(await http.patch<ProfileDto>(endpoints.account.me, body))
    } catch (error) {
      if (isApiError(error) && error.isVersionConflict) throw new ProfileConflict({ cause: error })
      throw toFormRejection(error, profileRejections)
    }
  },

  /** Uploads a logo; Account resizes and compresses it and returns the stored URL (PP-PROFILE-M01). */
  async uploadLogo(file: File): Promise<Profile> {
    const form = new FormData()
    form.append('file', file)
    try {
      return toProfile(await http.put<ProfileDto>(endpoints.account.logo, form, requestPolicies.imageUpload))
    } catch (error) {
      if (isApiError(error) && (error.status === 415 || error.code === ApiErrorCode.UNSUPPORTED_MEDIA_TYPE)) throw new LogoRejection('type', { cause: error })
      if (isApiError(error) && (error.status === 413 || error.code === ApiErrorCode.PAYLOAD_TOO_LARGE)) throw new LogoRejection('size', { cause: error })
      // The type and size are fine, but the image can't be read.
      if (isApiError(error) && error.fieldErrors.file) throw new LogoRejection('damaged', { cause: error })
      throw error
    }
  },
}
