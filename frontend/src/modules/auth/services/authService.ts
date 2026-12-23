/** Account Service auth calls. The only auth code that knows URLs and DTOs. */
import { endpoints } from '@/config/endpoints'
import { AuthErrorCode, type LoginRequest, type ProfileDto, type SessionResponse } from '@/shared/contract'
import { ApiErrorCode, http, isApiError } from '@/shared/http'

import { LoginFailure, type LoginFailureReason } from '../errors'
import type { AuthSession, LoginCredentials } from '../types'
import { isSessionUserDto, toAuthSession, toAuthUser, userFromProfile } from './mappers'

/** Backend codes → the module's failure reasons. Extend here when the Account contract lands. */
const failureByCode: Record<string, LoginFailureReason> = {
  [AuthErrorCode.INVALID_CREDENTIALS]: 'invalid',
  [AuthErrorCode.ACCOUNT_LOCKED]: 'locked',
  [AuthErrorCode.ACCOUNT_NOT_ACTIVATED]: 'inactive',
  [AuthErrorCode.SSO_ACCOUNT]: 'sso',
  [AuthErrorCode.AUTH_UNAVAILABLE]: 'unavailable',
  [ApiErrorCode.RATE_LIMITED]: 'rate-limited',
}

function toLoginFailure(error: unknown): LoginFailure {
  if (!isApiError(error)) return new LoginFailure('other', { cause: error })
  let reason: LoginFailureReason = failureByCode[error.code] ?? 'other'
  if (reason === 'other') {
    if (error.kind === 'network' || error.kind === 'timeout') reason = 'offline'
    else if (error.status === 401) reason = 'invalid'
    else if (error.status === 429) reason = 'rate-limited'
    else if (error.isUnavailable || error.status >= 500) reason = 'unavailable'
  }
  return new LoginFailure(reason, { retryAfterSeconds: error.retryAfterSeconds, cause: error })
}

export const authService = {
  /**
   * Silent sign-in on start-up: the refresh cookie buys a new access token. The HTTP client keeps
   * the token; the user comes from the reply, or from the profile if the reply has none.
   * Resolves null when there is no session (the refresh was refused with 400, 401 or 403); other
   * failures (offline, gateway down) reject so the app can offer a retry.
   */
  async restoreSession(): Promise<AuthSession | null> {
    let refreshed
    try {
      refreshed = await http.refreshAccessToken()
    } catch (error) {
      if (isApiError(error) && error.kind === 'http' && [400, 401, 403].includes(error.status)) return null
      throw error
    }
    const user = isSessionUserDto(refreshed.user) ? toAuthUser(refreshed.user) : userFromProfile(await http.get<ProfileDto>(endpoints.account.me))
    return { accessToken: refreshed.accessToken, expiresIn: refreshed.expiresIn, user }
  },

  /** Email or phone (+<dial code><digits>) and password. Rejects with a LoginFailure. */
  async login({ identifierType, identifier, password }: LoginCredentials): Promise<AuthSession> {
    const body: LoginRequest = { identifierType, identifier, password }
    try {
      return toAuthSession(await http.post<SessionResponse>(endpoints.auth.login, body))
    } catch (error) {
      throw toLoginFailure(error)
    }
  },

  async resendActivation(email: string): Promise<void> {
    await http.post(endpoints.auth.resendActivation, { email })
  },

  /** Revokes the access and refresh tokens (PP-LOGIN-M03). */
  async logout(): Promise<void> {
    await http.post(endpoints.auth.logout)
  },
}
