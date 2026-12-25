/**
 * Wire DTOs → the auth module's model. When the Account Service's real responses differ from the
 * proposal (field names, missing user on refresh), only this file and authService change.
 */
import type { ProfileDto, SessionResponse, SessionUserDto } from '@/shared/contract'

import type { AuthSession, AuthUser } from '../types'

export function toAuthUser(dto: SessionUserDto): AuthUser {
  return {
    id: dto.id,
    email: dto.email,
    companyName: dto.companyName,
    role: dto.role === 'RECEPTIONIST' ? 'RECEPTIONIST' : 'PROVIDER',
    authMethod: dto.authMethod === 'GOOGLE' ? 'GOOGLE' : 'LOCAL',
    countryOfResidence: dto.countryOfResidence,
    pmsEntitled: Boolean(dto.pmsEntitled),
  }
}

/** For responses that carry no user: build one from the profile. */
export function userFromProfile(profile: ProfileDto, pmsEntitled = false): AuthUser {
  return {
    id: profile.id,
    email: profile.email,
    companyName: profile.companyName,
    role: 'PROVIDER',
    authMethod: profile.authMethod,
    countryOfResidence: profile.countryOfResidence,
    pmsEntitled,
  }
}

export function isSessionUserDto(value: unknown): value is SessionUserDto {
  const user = value as Partial<SessionUserDto> | null
  return typeof user?.id === 'string' && typeof user.email === 'string'
}

export function toAuthSession(dto: SessionResponse): AuthSession {
  return { accessToken: dto.accessToken, expiresIn: dto.expiresIn, user: toAuthUser(dto.user) }
}
