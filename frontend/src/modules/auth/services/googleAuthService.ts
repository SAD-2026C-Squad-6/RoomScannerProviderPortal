/** Google sign-in and sign-up (PP-REG-U01–U02, LOGIN-U01). The only code that knows these URLs and DTOs. */
import { endpoints, googleSignInPage } from '@/config/endpoints'
import { env } from '@/config/env'
import { accountSettings } from '@/config/limits'
import { paths } from '@/config/routes'
import type { ProfileDto, SsoRegisterRequest, SsoSignInRequest, SsoSignInResponse } from '@/shared/contract'
import { FormRejection, toFormRejection } from '@/shared/errors'
import { http, isApiError } from '@/shared/http'

import { GoogleFailure } from '../errors'
import type { BusinessDetails, GoogleSignInResult, GoogleSignup } from '../types'
import { userFromProfile } from './mappers'

const SIGNUP_KEY = 'rs-google-signup'
const STATE_KEY = 'rs-google-state'

function toGoogleFailure(error: unknown): unknown {
  if (!isApiError(error)) return error
  if (error.status === 400) return new GoogleFailure('expired', { cause: error })
  if (error.isConflict) return new GoogleFailure('email-taken', { cause: error })
  return error
}

/** Shows the server's refusals on the form. The email comes from Google and has no field, so a taken one is a message for the whole form. */
function toSignupRejection(error: unknown): unknown {
  if (!isApiError(error)) return error
  if (error.fieldErrors.registrationToken)
    return new FormRejection({ formMessage: 'This sign-up step expired. Continue with Google again.', reason: 'expired', cause: error })
  if (!error.isConflict || error.issues.length === 0) return toFormRejection(error, { fieldNames: { phoneDialCode: 'phoneNumber' } })
  const fields: Record<string, string> = {}
  if (error.fieldErrors.phoneNumber) fields.phoneNumber = 'Another account already uses this phone number.'
  return new FormRejection({ fields, formMessage: error.fieldErrors.email && 'An account with this email already exists. Cancel, then sign in instead.', cause: error })
}

/** One exchange per code: codes are single-use, so a second mount must not spend it again. */
const exchanges = new Map<string, Promise<GoogleSignInResult>>()

/** Account's answers by code. Kept when the profile read after it fails, so Try again only repeats that read. */
const replies = new Map<string, SsoSignInResponse>()

async function signInWithCode(code: string): Promise<GoogleSignInResult> {
  let reply = replies.get(code)
  if (!reply) {
    const body: SsoSignInRequest = { token: code }
    try {
      reply = await http.post<SsoSignInResponse>(endpoints.auth.googleSignIn, body)
    } catch (error) {
      throw toGoogleFailure(error)
    }
    replies.set(code, reply)
  }

  if (reply.status === 'REGISTRATION_REQUIRED') {
    const signup: GoogleSignup = { registrationToken: reply.registrationToken, email: reply.email, expiresAt: Date.now() + accountSettings.googleSignupSeconds * 1000 }
    saveSignup(signup)
    return { kind: 'signup-required', signup }
  }

  // The reply has only a token, so the user is read from the profile, as after a password sign-in.
  const { accessToken } = reply
  const profile = await http.get<ProfileDto>(endpoints.account.me, { auth: false, headers: { Authorization: `Bearer ${accessToken}` } })
  saveSignup(null)
  return { kind: 'signed-in', session: { accessToken, expiresIn: accountSettings.accessTokenSeconds, user: userFromProfile(profile) } }
}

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
   * Where Continue with Google goes: a full-page visit to Google, which comes back to
   * /auth/google/callback?code=…&state=… In mock mode it comes straight back, as a returning
   * Google host, or as a new one when signing up.
   */
  signInUrl(intent: 'sign-in' | 'sign-up', state: string): string {
    if (env.apiMock) return `${paths.ssoCallback}?${new URLSearchParams({ code: `mock-${intent === 'sign-up' ? 'new' : 'returning'}`, state })}`
    const query = new URLSearchParams({
      client_id: env.googleClientId,
      redirect_uri: `${window.location.origin}${paths.ssoCallback}`,
      response_type: 'code',
      scope: 'openid email',
      state,
      // Always lets the host choose the account, also when only one is signed in to Google.
      prompt: 'select_account',
    })
    return `${googleSignInPage}?${query}`
  },

  /** A random value that Google sends back unchanged, so a return this tab didn't ask for is noticed. */
  createState(): string {
    return Array.from(crypto.getRandomValues(new Uint8Array(16)), (byte) => byte.toString(16).padStart(2, '0')).join('')
  },

  /** Before leaving for Google: the state to expect on the way back. */
  saveState(state: string): void {
    try {
      sessionStorage.setItem(STATE_KEY, state)
    } catch {
      // Storage blocked: the return can't be checked, so the host is asked to start again.
    }
  },

  /** Whether this return from Google belongs to a sign-in started on this tab. */
  matchesSavedState(state: string | null): boolean {
    try {
      return Boolean(state) && sessionStorage.getItem(STATE_KEY) === state
    } catch {
      return false
    }
  },

  /**
   * Trades the one-time code from the callback for a session, or a registration token for a new host.
   * Rejects with a GoogleFailure when a new try with this code can't help; other failures pass through.
   */
  exchange(code: string): Promise<GoogleSignInResult> {
    let pending = exchanges.get(code)
    if (!pending) {
      pending = signInWithCode(code).catch((error: unknown) => {
        // Offline or down: let Try again send it again.
        if (!(error instanceof GoogleFailure)) exchanges.delete(code)
        throw error
      })
      exchanges.set(code, pending)
    }
    return pending
  },

  /** The sign-up waiting to be finished on this tab, if its token is still good. */
  pendingSignup(): GoogleSignup | null {
    try {
      const saved = JSON.parse(sessionStorage.getItem(SIGNUP_KEY) ?? 'null') as GoogleSignup | null
      return saved && typeof saved.registrationToken === 'string' && saved.expiresAt > Date.now() ? saved : null
    } catch {
      return null
    }
  },

  cancelSignup(): void {
    saveSignup(null)
  },

  /**
   * Creates the host account for a Google sign-up with the details Google doesn't give; no
   * password (PP-REG-U02). Account doesn't sign the host in; they continue with Google once more.
   * Rejects with a FormRejection (reason "expired" when the token ran out).
   */
  async completeSignup(registrationToken: string, details: BusinessDetails): Promise<void> {
    const body: SsoRegisterRequest = {
      registrationToken,
      phoneDialCode: details.phone.dialCode,
      phoneNumber: details.phone.number,
      country: details.countryOfResidence,
      companyName: details.companyName,
      address: details.address,
    }
    try {
      await http.post(endpoints.auth.googleRegister, body)
    } catch (error) {
      throw toSignupRejection(error)
    }
    saveSignup(null)
  },
}
