/** Google sign-in and sign-up (PP-REG-U01–U02, LOGIN-U01). The only code that knows these URLs and DTOs. */
import { endpoints } from '@/config/endpoints'
import { env } from '@/config/env'
import { paths } from '@/config/routes'
import { AuthErrorCode, type CompleteProfileRequest, type SessionResponse, type SsoExchangeRequest, type SsoExchangeResponse } from '@/shared/contract'
import { toFormRejection, type RejectionRules } from '@/shared/errors'
import { http, isApiError } from '@/shared/http'
import { toE164 } from '@/utils/validation'

import { GoogleFailure } from '../errors'
import type { AuthSession, BusinessDetails, GoogleSignInResult, GoogleSignup } from '../types'
import { toAuthSession } from './mappers'

const SIGNUP_KEY = 'rs-google-signup'

function toGoogleFailure(error: unknown): unknown {
  if (!isApiError(error) || error.kind !== 'http') return error
  if (error.code === AuthErrorCode.TICKET_EXPIRED || error.status === 400 || error.status === 404)
    return new GoogleFailure('expired', { cause: error })
  return error
}

const completeRejections: RejectionRules = {
  fieldNames: { residenceCountry: 'country', phone: 'phoneNumber' },
  codes: { [AuthErrorCode.TICKET_EXPIRED]: { message: 'This sign-up step expired. Continue with Google again.', reason: 'expired' } },
}

/** One exchange per code: codes are single-use, so a second mount must not spend it again. */
const exchanges = new Map<string, Promise<GoogleSignInResult>>()

function saveSignup(signup: GoogleSignup | null) {
  try {
    if (signup) sessionStorage.setItem(SIGNUP_KEY, JSON.stringify(signup))
    else sessionStorage.removeItem(SIGNUP_KEY)
  } catch {
    // Storage blocked: the host is asked to continue with Google again.
  }
}

export const googleAuthService = {
  /**
   * Where Continue with Google goes: a full-page visit to the gateway, which runs the Google
   * sign-in and comes back to /auth/sso/callback?code=… In mock mode it comes straight back, as a
   * returning Google host, or as a new one when signing up.
   */
  signInUrl(intent: 'sign-in' | 'sign-up'): string {
    if (env.apiMock) return `${paths.ssoCallback}?code=mock-${intent === 'sign-up' ? 'new' : 'returning'}`
    return `${env.gatewayUrl}${endpoints.auth.googleStart}`
  },

  /** Trades the one-time code from the callback for a session, or a sign-up ticket for a new host. */
  exchange(code: string): Promise<GoogleSignInResult> {
    let pending = exchanges.get(code)
    if (!pending) {
      const body: SsoExchangeRequest = { code }
      pending = http.post<SsoExchangeResponse>(endpoints.auth.googleExchange, body).then(
        (reply): GoogleSignInResult => {
          if (reply.status === 'SIGNUP_REQUIRED') {
            const signup: GoogleSignup = { ticket: reply.ticket, email: reply.email, expiresAt: Date.parse(reply.expiresAt) }
            saveSignup(signup)
            return { kind: 'signup-required', signup }
          }
          saveSignup(null)
          return { kind: 'signed-in', session: toAuthSession(reply) }
        },
        (error: unknown) => {
          const failure = toGoogleFailure(error)
          if (!(failure instanceof GoogleFailure)) exchanges.delete(code)
          throw failure
        },
      )
      exchanges.set(code, pending)
    }
    return pending
  },

  /** The sign-up waiting to be finished on this tab, if its ticket is still good. */
  pendingSignup(): GoogleSignup | null {
    try {
      const saved = JSON.parse(sessionStorage.getItem(SIGNUP_KEY) ?? 'null') as GoogleSignup | null
      return saved && typeof saved.ticket === 'string' && saved.expiresAt > Date.now() ? saved : null
    } catch {
      return null
    }
  },

  cancelSignup(): void {
    saveSignup(null)
  },

  /**
   * Creates the host account for a Google sign-up with the details Google doesn't give; no
   * password (PP-REG-U02). Rejects with a FormRejection (reason "expired" when the ticket ran out).
   */
  async completeSignup(ticket: string, details: BusinessDetails): Promise<AuthSession> {
    const body: CompleteProfileRequest = {
      ticket,
      phone: toE164(details.phone.dialCode, details.phone.number),
      residenceCountry: details.countryOfResidence,
      companyName: details.companyName,
      address: details.address,
    }
    try {
      const session = toAuthSession(await http.post<SessionResponse>(endpoints.auth.completeProfile, body))
      saveSignup(null)
      return session
    } catch (error) {
      throw toFormRejection(error, completeRejections)
    }
  },
}
