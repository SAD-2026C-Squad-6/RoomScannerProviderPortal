/**
 * Mock sign-in that accepts any details, with reserved values to reach every error the UI must
 * tell apart (PP-LOGIN-M02, U06; PP-REG-S02, S03). See src/mocks/README.md.
 */
import { http, HttpResponse } from 'msw'

import { endpoints } from '@/config/endpoints'
import type {
  AccessTokenResponse,
  AuthMethod,
  RegisterRequest,
  SignInRequest,
  SsoRegisterRequest,
  SsoSignInRequest,
  SsoSignInResponse,
} from '@/shared/contract'

import { db } from '../db'
import { accountError, apiError, issueToken, latency, readJson, serviceDown } from '../respond'

const SESSION_KEY = 'rs-mock-session'
const LOCK_WINDOW_MS = 60_000
const MAX_FAILURES = 5

/** Who is signed in; the website reads the rest from the profile. */
interface MockUser {
  email: string
  authMethod: AuthMethod
}

/** Stands in for the HttpOnly refresh cookie: survives a reload, not a closed tab. */
function storeSession(user: MockUser | null) {
  try {
    if (user) globalThis.sessionStorage?.setItem(SESSION_KEY, JSON.stringify(user))
    else globalThis.sessionStorage?.removeItem(SESSION_KEY)
  } catch {
    // Storage blocked: the session simply won't survive a reload.
  }
}

function storedSession(): MockUser | null {
  try {
    const raw = globalThis.sessionStorage?.getItem(SESSION_KEY)
    return raw ? (JSON.parse(raw) as MockUser) : null
  } catch {
    return null
  }
}

function startSession(user: MockUser, identifier = ''): AccessTokenResponse {
  // "shortlived" in the identifier: a 20 s token, to watch silent refresh work (PP-LOGIN, US-0611).
  const expiresIn = identifier.includes('shortlived') ? 20 : 900
  storeSession(user)
  return { accessToken: issueToken(expiresIn) }
}

function recentFailures(identifier: string) {
  const now = Date.now()
  const recent = (db.failedLogins.get(identifier) ?? []).filter((at) => now - at < LOCK_WINDOW_MS)
  db.failedLogins.set(identifier, recent)
  return recent
}

/** Like Account, without Retry-After: only the gateway's rate limit says how long to wait. */
function lockedResponse() {
  return accountError(429, 'Too many failed sign-ins. This account is locked for now. Please try again later')
}

export const authHandlers = [
  http.post(endpoints.auth.login, async ({ request }) => {
    await latency()
    const body = await readJson<SignInRequest>(request)
    const signInEmail = (body?.email ?? '').trim().toLowerCase()
    const identifier = signInEmail || `${body?.phoneDialCode ?? ''}${body?.phoneNumber ?? ''}`
    if (!identifier || !body?.password) {
      return accountError(400, 'Some fields are invalid.', {
        ...(identifier ? {} : { email: { code: 'INVALID_VALUE', message: 'Required.' } }),
        ...(body?.password ? {} : { password: { code: 'INVALID_VALUE', message: 'Required.' } }),
      })
    }
    const down = serviceDown('auth')
    if (down || identifier.includes('unavailable')) return down ?? accountError(503, 'Sign-in is temporarily unavailable. Try again shortly.')
    if (identifier.includes('busy')) return accountError(429, 'Too many requests. Try again in 5 s.', undefined, { 'Retry-After': '5' })

    const failures = recentFailures(identifier)
    if (failures.length >= MAX_FAILURES) return lockedResponse()
    if (body.password.startsWith('wrong')) {
      failures.push(Date.now())
      if (failures.length >= MAX_FAILURES) return lockedResponse()
      return accountError(401, 'The email, phone number or password is incorrect')
    }
    if (identifier.includes('inactive') || db.pendingActivation.has(identifier))
      return accountError(403, 'Your account is not activated yet. Please open the link in the activation email')

    db.failedLogins.delete(identifier)
    // The profile read next is this user's.
    db.profile = { ...db.profile, email: signInEmail || db.profile.email, authProvider: 'LOCAL' }
    return HttpResponse.json(startSession({ email: db.profile.email, authMethod: 'LOCAL' }, identifier))
  }),

  http.post(endpoints.auth.refresh, async () => {
    await latency()
    const user = storedSession()
    if (!user) return apiError(401, 'UNAUTHORIZED', 'No session.')
    // The mock data starts over on a reload, so make the profile read next this user's again.
    db.profile = { ...db.profile, email: user.email, authProvider: user.authMethod }
    return HttpResponse.json(startSession(user, user.email))
  }),

  http.post(endpoints.auth.logout, async () => {
    await latency()
    storeSession(null)
    return new HttpResponse(null, { status: 204 })
  }),

  http.post(endpoints.auth.register, async ({ request }) => {
    await latency()
    const down = serviceDown('auth')
    if (down) return down
    const body = await readJson<RegisterRequest>(request)
    const required: (keyof RegisterRequest)[] = ['email', 'phoneDialCode', 'phoneNumber', 'country', 'companyName', 'address', 'password', 'repeatPassword']
    const missing = required.filter((field) => !String(body?.[field] ?? '').trim())
    if (missing.length) return accountError(400, 'Some fields are invalid.', Object.fromEntries(missing.map((field) => [field, { code: 'REQUIRED', message: 'Required' }])))
    const email = body!.email!.trim().toLowerCase()
    const taken = {
      ...(email.startsWith('taken') && { email: { code: 'OCCUPIED', message: 'Email has already been registered' } }),
      ...(body!.phoneNumber!.startsWith('999') && { phoneNumber: { code: 'OCCUPIED', message: 'Phone number has already been registered' } }),
    }
    if (Object.keys(taken).length) return accountError(409, 'Some fields are already in use.', taken)
    db.pendingActivation.add(email)
    return new HttpResponse(null, { status: 201 })
  }),

  http.post(endpoints.auth.activate, async ({ request }) => {
    await latency()
    const token = (await readJson<{ token: string }>(request))?.token ?? ''
    if (!token || token.includes('expired'))
      return accountError(400, 'Some fields are invalid.', { token: { code: 'INVALID_VALUE', message: 'This activation link is invalid or has expired' } })
    db.pendingActivation.clear()
    return new HttpResponse(null, { status: 204 })
  }),

  http.post(endpoints.auth.resendActivation, async () => {
    await latency()
    return new HttpResponse(null, { status: 204 })
  }),

  // Google: the browser goes to /auth/google/callback?code=… itself in mock mode (a service worker
  // can't answer a full-page navigation). "new" in the code starts the complete-profile step.
  http.post(endpoints.auth.googleSignIn, async ({ request }) => {
    await latency()
    const code = (await readJson<SsoSignInRequest>(request))?.token ?? ''
    if (!code || code.includes('expired'))
      return accountError(400, 'Some fields are invalid.', { token: { code: 'INVALID_VALUE', message: 'Google sign-in failed. Please try again' } })
    if (code.includes('taken'))
      return accountError(409, 'Some fields are already in use.', { email: { code: 'OCCUPIED', message: 'Email has already been registered' } })
    if (code.includes('new')) {
      const reply: SsoSignInResponse = { status: 'REGISTRATION_REQUIRED', registrationToken: `token-${code}`, email: 'new.host@gmail.com' }
      return HttpResponse.json(reply)
    }
    // The profile read next is this user's.
    db.profile = { ...db.profile, email: 'owner.google@gmail.com', authProvider: 'GOOGLE' }
    const reply: SsoSignInResponse = { status: 'LOGGED_IN', ...startSession({ email: db.profile.email, authMethod: 'GOOGLE' }) }
    return HttpResponse.json(reply)
  }),

  // Like Account: creates the account and signs nobody in.
  http.post(endpoints.auth.googleRegister, async ({ request }) => {
    await latency()
    const body = await readJson<SsoRegisterRequest>(request)
    const required: (keyof SsoRegisterRequest)[] = ['registrationToken', 'phoneDialCode', 'phoneNumber', 'country', 'companyName', 'address']
    const missing = required.filter((field) => !String(body?.[field] ?? '').trim())
    if (missing.length) return accountError(400, 'Some fields are invalid.', Object.fromEntries(missing.map((field) => [field, { code: 'REQUIRED', message: 'Required' }])))
    if (body!.registrationToken!.includes('expired'))
      return accountError(400, 'Some fields are invalid.', { registrationToken: { code: 'INVALID_VALUE', message: 'Your sign-up has expired. Sign in with Google again' } })
    const taken = {
      ...(body!.registrationToken!.includes('late') && { email: { code: 'OCCUPIED', message: 'Email has already been registered' } }),
      ...(body!.phoneNumber!.startsWith('999') && { phoneNumber: { code: 'OCCUPIED', message: 'Phone number has already been registered' } }),
    }
    if (Object.keys(taken).length) return accountError(409, 'The email or phone number is already registered.', taken)
    return new HttpResponse(null, { status: 201 })
  }),
]

export const mockSessionStorageKey = SESSION_KEY
