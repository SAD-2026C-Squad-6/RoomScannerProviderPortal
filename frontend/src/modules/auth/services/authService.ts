/** Account Service auth calls. The only auth code that knows URLs and DTOs. */
import { endpoints } from '@/config/endpoints'
import type { ProfileDto } from '@/shared/contract'
import { http, isApiError } from '@/shared/http'

import type { AuthSession } from '../types'
import { isSessionUserDto, toAuthUser, userFromProfile } from './mappers'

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

  /** Revokes the access and refresh tokens (PP-LOGIN-M03). */
  async logout(): Promise<void> {
    await http.post(endpoints.auth.logout)
  },
}
