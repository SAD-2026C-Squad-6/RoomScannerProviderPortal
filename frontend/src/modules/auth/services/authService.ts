/** Account Service auth calls. The only auth code that knows URLs and DTOs. */
import { dialCodes } from '@/config/countries'
import { endpoints } from '@/config/endpoints'
import { accountSettings } from '@/config/limits'
import type { AccessTokenResponse, ActivateRequest, RegisterRequest, ResendActivationRequest, ProfileDto, SignInRequest } from '@/shared/contract'
import { FormRejection, toFormRejection, type RejectionRules } from '@/shared/errors'
import { http, isApiError } from '@/shared/http'
import { identifierKind, splitInternationalPhone } from '@/utils/validation'

import { ActivationFailure, LoginFailure, type LoginFailureReason } from '../errors'
import type { AuthSession, LoginCredentials, Registration } from '../types'
import { userFromProfile } from './mappers'

/** Wire field names → LoginForm field names, for an email or phone the server finds malformed. */
const signInRejections: RejectionRules = {
  fieldNames: { email: 'identifier', phoneDialCode: 'identifier', phoneNumber: 'identifier' },
}

/** Shows the server's refusals on the RegisterForm's fields. A 409 says what another account already has: the email, the phone number or both. */
function toRegistrationRejection(error: unknown): unknown {
  if (!isApiError(error) || !error.isConflict || error.issues.length === 0) return toFormRejection(error, { fieldNames: { phoneDialCode: 'phoneNumber' } })
  const fields: Record<string, string> = {}
  if (error.fieldErrors.email) fields.email = 'An account with this email already exists.'
  if (error.fieldErrors.phoneNumber) fields.phoneNumber = 'Another account already uses this phone number.'
  return new FormRejection({ fields, reason: fields.email && 'email-taken', cause: error })
}

function toActivationFailure(error: unknown): unknown {
  return isApiError(error) && error.status === 400 ? new ActivationFailure({ cause: error }) : error
}

/** One request per token: a second mount (StrictMode, a re-render) must not send it again. */
const activations = new Map<string, Promise<void>>()

/** The server sends no error codes for sign-in, so the status says why it failed. */
function toLoginFailure(error: unknown): LoginFailure {
  if (!isApiError(error)) return new LoginFailure('other', { cause: error })
  let reason: LoginFailureReason = 'other'
  if (error.kind === 'network' || error.kind === 'timeout') reason = 'offline'
  else if (error.status === 401) reason = 'invalid'
  else if (error.status === 403) reason = 'inactive'
  // A locked account and the gateway's rate limit are both 429, but only the gateway says how long to wait.
  else if (error.status === 429) reason = error.retryAfterSeconds === undefined ? 'locked' : 'rate-limited'
  else if (error.status >= 500) reason = 'unavailable'
  return new LoginFailure(reason, { retryAfterSeconds: error.retryAfterSeconds, cause: error })
}

export const authService = {
  /**
   * Silent sign-in on start-up: the refresh cookie buys a new access token. The HTTP client keeps
   * the token, and the user is read from the profile with it.
   * Resolves null when there is no session (the refresh was refused with 400, 401 or 403); other
   * failures (offline, gateway down) reject so the app can offer a retry.
   */
  async restoreSession(): Promise<AuthSession | null> {
    let accessToken: string
    try {
      accessToken = (await http.refreshAccessToken()).accessToken
    } catch (error) {
      if (isApiError(error) && error.kind === 'http' && [400, 401, 403].includes(error.status)) return null
      throw error
    }
    const profile = await http.get<ProfileDto>(endpoints.account.me)
    return { accessToken, expiresIn: accountSettings.accessTokenSeconds, user: userFromProfile(profile) }
  },

  /** Email or phone (+<dial code><digits>) and password. Rejects with a LoginFailure, or a FormRejection for a malformed field. */
  async login({ identifierType, identifier, password }: LoginCredentials): Promise<AuthSession> {
    const phone = identifierType === 'PHONE' ? splitInternationalPhone(identifier, dialCodes) : null
    const body: SignInRequest = phone ? { phoneDialCode: phone.dialCode, phoneNumber: phone.number, password } : { email: identifier, password }
    let accessToken: string
    try {
      accessToken = (await http.post<AccessTokenResponse>(endpoints.auth.login, body)).accessToken
    } catch (error) {
      const rejection = toFormRejection(error, signInRejections)
      throw rejection instanceof FormRejection ? rejection : toLoginFailure(error)
    }

    // The reply has only a token, so the user is read from the profile. The session starts after
    // that, so the HTTP client doesn't have the token yet and it is passed by hand.
    try {
      const profile = await http.get<ProfileDto>(endpoints.account.me, { auth: false, headers: { Authorization: `Bearer ${accessToken}` } })
      return { accessToken, expiresIn: accountSettings.accessTokenSeconds, user: userFromProfile(profile) }
    } catch (error) {
      // The password was right, so this must not read as a wrong one.
      throw new LoginFailure('other', { cause: error })
    }
  },

  /**
   * Creates a pending account; the Account Service emails an activation link (PP-REG-S03).
   * Rejects with a FormRejection for field problems and a taken email or phone number
   * (PP-REG-S02); other failures pass through.
   */
  async register(registration: Registration): Promise<void> {
    const body: RegisterRequest = {
      email: registration.email,
      phoneDialCode: registration.phone.dialCode,
      phoneNumber: registration.phone.number,
      country: registration.countryOfResidence,
      companyName: registration.companyName,
      address: registration.address,
      password: registration.password,
      repeatPassword: registration.repeatPassword,
    }
    try {
      await http.post(endpoints.auth.register, body)
    } catch (error) {
      throw toRegistrationRejection(error)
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

  /**
   * Asks for a new activation link by email or phone (+<dial code><digits>). Account answers the
   * same when it sends nothing: no such account, already confirmed, or asked too often.
   */
  async resendActivation(identifier: string): Promise<void> {
    const phone = identifierKind(identifier) === 'PHONE' ? splitInternationalPhone(identifier, dialCodes) : null
    const body: ResendActivationRequest = phone ? { phoneDialCode: phone.dialCode, phoneNumber: phone.number } : { email: identifier }
    await http.post(endpoints.auth.resendActivation, body)
  },

  /** Revokes the access and refresh tokens (PP-LOGIN-M03). Signing out twice is safe, so a passing failure is retried. */
  async logout(): Promise<void> {
    await http.post(endpoints.auth.logout, undefined, { idempotent: true })
  },
}
