/**
 * Wire DTOs → the auth module's model. When the Account Service's real responses differ from the
 * proposal (field names, missing user on refresh), only this file and authService change.
 */
import type { ProfileDto } from '@/shared/contract'

import type { AuthUser } from '../types'

/** Sign-in replies carry no user, so it is built from the profile. */
export function userFromProfile(profile: ProfileDto, pmsEntitled = false): AuthUser {
  return {
    id: profile.id,
    email: profile.email,
    companyName: profile.companyName,
    role: 'PROVIDER',
    authMethod: profile.authProvider,
    countryOfResidence: profile.country,
    logoUrl: profile.logoUrl,
    pmsEntitled,
  }
}
