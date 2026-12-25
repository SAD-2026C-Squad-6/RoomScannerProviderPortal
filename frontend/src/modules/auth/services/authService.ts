/** Account Service auth calls. The only auth code that knows URLs and DTOs. */
import { endpoints } from '@/config/endpoints'
import { AuthErrorCode, type ActivateRequest, type LoginRequest, type ProfileDto, type RegisterRequest, type RegisterResponse, type SessionResponse } from '@/shared/contract'
import { toFormRejection, type RejectionRules } from '@/shared/errors'
import { ApiErrorCode, http, isApiError } from '@/shared/http'

import { ActivationFailure, LoginFailure, type ActivationFailureReason, type LoginFailureReason } from '../errors'
import type { AuthSession, LoginCredentials, Registration } from '../types'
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

/** Wire field names → RegisterForm field names, and refusals the form shows in place. */
const registrationRejections: RejectionRules = {
  fieldNames: { residenceCountry: 'country', phone: 'phoneNumber' },
  codes: {
    [AuthErrorCode.EMAIL_TAKEN]: { field: 'email', message: 'An account with this email already exists.', reason: 'email-taken' },
  },
}

const activationFailureByCode: Record<string, ActivationFailureReason> = {
  [AuthErrorCode.TOKEN_EXPIRED]: 'expired',
  [AuthErrorCode.TOKEN_USED]: 'used',
}

function toActivationFailure(error: unknown): unknown {
  if (!isApiError(error) || error.kind !== 'http') return error
  const reason = activationFailureByCode[error.code] ?? (error.status === 400 || error.status === 404 ? 'invalid' : undefined)
  return reason ? new ActivationFailure(reason, { cause: error }) : error
}

/**
 * One request per token: the link is single-use, so a second mount (StrictMode, a re-render) must
 * not send it again and be told it was "already used".
 */
const activations = new Map<string, Promise<void>>()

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

  /**
   * Creates a pending account; the Account Service emails an activation link (PP-REG-S03).
   * Resolves the email the link went to. Rejects with a FormRejection for field problems and a
   * taken email (PP-REG-S02); other failures pass through.
   */
  async register(registration: Registration): Promise<string> {
    const body: RegisterRequest = {
      email: registration.email,
      phone: registration.phone,
      residenceCountry: registration.countryOfResidence,
      companyName: registration.companyName,
      address: registration.address,
      password: registration.password,
    }
    try {
      const reply = await http.post<RegisterResponse>(endpoints.auth.register, body)
      return reply?.email ?? registration.email
    } catch (error) {
      throw toFormRejection(error, registrationRejections)
    }
  },

  /** Confirms the email from the link (PP-REG-S03). Rejects with an ActivationFailure for a bad link. */
  activate(token: string): Promise<void> {
    let pending = activations.get(token)
    if (!pending) {
      const body: ActivateRequest = { token }
      pending = http.post(endpoints.auth.activate, body).then(
        () => undefined,
        (error: unknown) => {
          const failure = toActivationFailure(error)
          // Offline or down: let Try again send it again.
          if (!(failure instanceof ActivationFailure)) activations.delete(token)
          throw failure
        },
      )
      activations.set(token, pending)
    }
    return pending
  },

  async resendActivation(email: string): Promise<void> {
    await http.post(endpoints.auth.resendActivation, { email })
  },

  /** Revokes the access and refresh tokens (PP-LOGIN-M03). */
  async logout(): Promise<void> {
    await http.post(endpoints.auth.logout)
  },
}
