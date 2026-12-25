/**
 * Mock sign-in that accepts any details, with reserved values to reach every error the UI must
 * tell apart (PP-LOGIN-M02, U06; PP-REG-S02, S03). See src/mocks/README.md.
 */
import { http, HttpResponse } from 'msw'

import { endpoints } from '@/config/endpoints'
import {
  AuthErrorCode,
  type CompleteProfileRequest,
  type LoginRequest,
  type RegisterRequest,
  type SessionResponse,
  type SessionUserDto,
  type SsoExchangeResponse,
} from '@/shared/contract'

import { db } from '../db'
import { apiError, issueToken, latency, readJson, serviceDown } from '../respond'

const SESSION_KEY = 'rs-mock-session'
const LOCK_WINDOW_MS = 60_000
const MAX_FAILURES = 5

/** Stands in for the HttpOnly refresh cookie: survives a reload, not a closed tab. */
function storeSession(user: SessionUserDto | null) {
  try {
    if (user) globalThis.sessionStorage?.setItem(SESSION_KEY, JSON.stringify(user))
    else globalThis.sessionStorage?.removeItem(SESSION_KEY)
  } catch {
    // Storage blocked: the session simply won't survive a reload.
  }
}

function storedSession(): SessionUserDto | null {
  try {
    const raw = globalThis.sessionStorage?.getItem(SESSION_KEY)
    return raw ? (JSON.parse(raw) as SessionUserDto) : null
  } catch {
    return null
  }
}

function sessionFor(user: SessionUserDto, identifier = ''): SessionResponse {
  // "shortlived" in the identifier: a 20 s token, to watch silent refresh work (PP-LOGIN, US-0611).
  const expiresIn = identifier.includes('shortlived') ? 20 : 900
  storeSession(user)
  return { accessToken: issueToken(expiresIn), expiresIn, user }
}

function userFor(email: string, authMethod: SessionUserDto['authMethod'] = 'LOCAL'): SessionUserDto {
  return {
    id: db.profile.id,
    email: email || db.profile.email,
    companyName: db.profile.companyName,
    role: email.startsWith('reception') ? 'RECEPTIONIST' : 'PROVIDER',
    authMethod,
    countryOfResidence: db.profile.countryOfResidence,
    pmsEntitled: db.pms.status === 'ACTIVE',
  }
}

function recentFailures(identifier: string) {
  const now = Date.now()
  const recent = (db.failedLogins.get(identifier) ?? []).filter((at) => now - at < LOCK_WINDOW_MS)
  db.failedLogins.set(identifier, recent)
  return recent
}

function lockedResponse(failures: number[]) {
  const retryAfter = Math.max(1, Math.ceil((failures[0]! + LOCK_WINDOW_MS - Date.now()) / 1000))
  return apiError(429, AuthErrorCode.ACCOUNT_LOCKED, 'Too many failed attempts.', undefined, { 'Retry-After': String(retryAfter) })
}

export const authHandlers = [
  http.post(endpoints.auth.login, async ({ request }) => {
    await latency()
    const body = await readJson<LoginRequest>(request)
    const identifier = (body?.identifier ?? '').trim().toLowerCase()
    if (!identifier || !body?.password || (body.identifierType !== 'EMAIL' && body.identifierType !== 'PHONE')) {
      return apiError(400, 'INVALID_REQUEST', 'Enter your email or phone and password.', [
        ...(identifier ? [] : [{ field: 'identifier', issue: 'Required.' }]),
        ...(body?.password ? [] : [{ field: 'password', issue: 'Required.' }]),
      ])
    }
    const down = serviceDown('auth')
    if (down || identifier.includes('unavailable')) return down ?? apiError(503, AuthErrorCode.AUTH_UNAVAILABLE, 'Sign-in is unavailable right now.')

    const failures = recentFailures(identifier)
    if (failures.length >= MAX_FAILURES) return lockedResponse(failures)
    if (body.password.startsWith('wrong')) {
      failures.push(Date.now())
      if (failures.length >= MAX_FAILURES) return lockedResponse(failures)
      return apiError(401, AuthErrorCode.INVALID_CREDENTIALS, 'Email/phone or password is incorrect.')
    }
    if (identifier.includes('inactive') || db.pendingActivation.has(identifier))
      return apiError(403, AuthErrorCode.ACCOUNT_NOT_ACTIVATED, 'Activate your account first.')
    if (identifier.includes('google')) return apiError(409, AuthErrorCode.SSO_ACCOUNT, 'This account uses Google sign-in.')

    db.failedLogins.delete(identifier)
    const email = body.identifierType === 'EMAIL' ? identifier : db.profile.email
    return HttpResponse.json(sessionFor(userFor(email), identifier))
  }),

  http.post(endpoints.auth.refresh, async () => {
    await latency()
    const user = storedSession()
    if (!user) return apiError(401, 'UNAUTHORIZED', 'No session.')
    return HttpResponse.json(sessionFor(user, user.email))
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
    const required: (keyof RegisterRequest)[] = ['email', 'phone', 'residenceCountry', 'companyName', 'address', 'password']
    const missing = required.filter((field) => !String(body?.[field] ?? '').trim())
    if (missing.length) return apiError(400, 'INVALID_REQUEST', 'Some details are missing.', missing.map((field) => ({ field, issue: 'Required.' })))
    const email = body!.email!.trim().toLowerCase()
    if (email.startsWith('taken'))
      return apiError(409, AuthErrorCode.EMAIL_TAKEN, 'An account with this email already exists.', [
        { field: 'email', issue: 'An account with this email already exists.' },
      ])
    db.pendingActivation.add(email)
    return HttpResponse.json({ email }, { status: 201 })
  }),

  http.post(endpoints.auth.activate, async ({ request }) => {
    await latency()
    const token = (await readJson<{ token: string }>(request))?.token ?? ''
    if (!token) return apiError(400, 'INVALID_REQUEST', 'The link is missing its token.', [{ field: 'token', issue: 'Required.' }])
    if (token.includes('expired')) return apiError(400, AuthErrorCode.TOKEN_EXPIRED, 'This link has expired.')
    if (token.includes('used')) return apiError(409, AuthErrorCode.TOKEN_USED, 'This link was already used.')
    db.pendingActivation.clear()
    return HttpResponse.json({ email: db.profile.email })
  }),

  http.post(endpoints.auth.resendActivation, async () => {
    await latency()
    return new HttpResponse(null, { status: 202 })
  }),

  // Google: the browser goes to /auth/sso/callback?code=… itself in mock mode (a service worker
  // can't answer a full-page navigation). "new" in the code starts the complete-profile step.
  http.post(endpoints.auth.googleExchange, async ({ request }) => {
    await latency()
    const code = (await readJson<{ code: string }>(request))?.code ?? ''
    if (!code || code.includes('expired')) return apiError(400, AuthErrorCode.TICKET_EXPIRED, 'The Google sign-in expired. Try again.')
    if (code.includes('new')) {
      const body: SsoExchangeResponse = { status: 'SIGNUP_REQUIRED', ticket: `ticket-${code}`, email: 'new.host@gmail.com', expiresAt: new Date(Date.now() + 600_000).toISOString() }
      return HttpResponse.json(body)
    }
    const body: SsoExchangeResponse = { status: 'SIGNED_IN', ...sessionFor(userFor('owner.google@gmail.com', 'GOOGLE')) }
    return HttpResponse.json(body)
  }),

  http.post(endpoints.auth.completeProfile, async ({ request }) => {
    await latency()
    const body = await readJson<CompleteProfileRequest>(request)
    if (!body?.ticket || body.ticket.includes('expired')) return apiError(400, AuthErrorCode.TICKET_EXPIRED, 'The sign-up step expired. Continue with Google again.')
    const required: (keyof CompleteProfileRequest)[] = ['phone', 'residenceCountry', 'companyName', 'address']
    const missing = required.filter((field) => !String(body[field] ?? '').trim())
    if (missing.length) return apiError(400, 'INVALID_REQUEST', 'Some details are missing.', missing.map((field) => ({ field, issue: 'Required.' })))
    db.profile = { ...db.profile, companyName: body.companyName!, phone: body.phone!, address: body.address!, countryOfResidence: body.residenceCountry!, authMethod: 'GOOGLE' }
    return HttpResponse.json(sessionFor(userFor('new.host@gmail.com', 'GOOGLE')), { status: 201 })
  }),
]

export const mockSessionStorageKey = SESSION_KEY
