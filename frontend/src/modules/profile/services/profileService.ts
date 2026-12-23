/** Account profile calls. Account has no published contract yet (context.md §10.2): keep its names here. */
import { endpoints, requestPolicies } from '@/config/endpoints'
import type { PatchProfileRequest, ProfileDto } from '@/shared/contract'
import { toFormRejection } from '@/shared/errors'
import { ApiErrorCode, http, isApiError } from '@/shared/http'

import { LogoRejection, ProfileConflict } from '../errors'
import type { Profile, ProfileChanges } from '../types'

function toProfile(dto: ProfileDto): Profile {
  return {
    id: dto.id,
    email: dto.email,
    companyName: dto.companyName,
    phone: dto.phone,
    address: dto.address,
    country: dto.countryOfResidence,
    category: dto.providerCategory,
    logoUrl: dto.logoUrl,
    signInMethod: dto.authMethod === 'GOOGLE' ? 'google' : 'password',
    version: dto.version,
  }
}

/** Wire field → the profile form's field. */
const fieldNames = { countryOfResidence: 'country', phone: 'phoneNumber', providerCategory: 'category' }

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
      companyName: changes.companyName,
      phone: changes.phone,
      address: changes.address,
      countryOfResidence: changes.country,
      providerCategory: changes.category,
    }
    try {
      return toProfile(await http.patch<ProfileDto>(endpoints.account.me, body))
    } catch (error) {
      if (isApiError(error) && error.isVersionConflict) throw new ProfileConflict({ cause: error })
      throw toFormRejection(error, { fieldNames })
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
      throw error
    }
  },
}
