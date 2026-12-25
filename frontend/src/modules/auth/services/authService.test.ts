import { endpoints } from '@/config/endpoints'
import { db } from '@/mocks'
import { FormRejection } from '@/shared/errors'
import { http, HttpResponse, mockServer, setupMockApi, signInForNextRender } from '@/test/mockApi'

import { ActivationFailure, LoginFailure } from '../errors'
import type { Registration } from '../types'
import { authService } from './authService'

setupMockApi()

const registration: Registration = {
  email: 'new.owner@example.com',
  phone: '+84912345678',
  countryOfResidence: 'VN',
  companyName: 'Lotus Stay',
  address: '9 Le Loi, Hue',
  password: 'Str0ng!pass',
}

const failureOf = (promise: Promise<unknown>) => promise.then(() => null, (error: unknown) => error)
const loginWith = (identifier: string, password = 'Str0ng!pass') => authService.login({ identifierType: 'EMAIL', identifier, password })

describe('authService.restoreSession (PP-LOGIN-M02)', () => {
  it('resolves null when there is no session to restore', async () => {
    expect(await authService.restoreSession()).toBeNull()
  })

  it('restores the user the refresh reply carries', async () => {
    signInForNextRender()
    const session = await authService.restoreSession()
    expect(session?.accessToken).toBeTruthy()
    expect(session?.user).toMatchObject({ email: 'owner@sunrisehomestay.vn', role: 'PROVIDER', authMethod: 'LOCAL' })
  })

  it('reads the profile when the refresh reply has no user', async () => {
    signInForNextRender()
    mockServer.use(http.post(endpoints.auth.refresh, () => HttpResponse.json({ accessToken: 'jwe-mock', expiresIn: 900 }), { once: true }))
    mockServer.use(http.get(endpoints.account.me, () => HttpResponse.json(db.profile), { once: true }))
    const session = await authService.restoreSession()
    expect(session).toMatchObject({ accessToken: 'jwe-mock', expiresIn: 900, user: { id: db.profile.id, companyName: 'Sunrise Homestay', role: 'PROVIDER', pmsEntitled: false } })
  })

  it('rejects when the sign-in service can’t be reached, so the app can offer a retry', async () => {
    mockServer.use(http.post(endpoints.auth.refresh, () => HttpResponse.json({ code: 'SERVICE_UNAVAILABLE', message: 'Down' }, { status: 503 })))
    expect(await failureOf(authService.restoreSession())).toMatchObject({ status: 503 })
  })
})

describe('authService.login (PP-LOGIN-S01)', () => {
  it('signs in and maps the user', async () => {
    const session = await loginWith('reception@sunrisehomestay.vn')
    expect(session.user).toMatchObject({ email: 'reception@sunrisehomestay.vn', role: 'RECEPTIONIST' })
    expect(session.expiresIn).toBe(900)
  })

  it.each([
    ['owner@sunrisehomestay.vn', 'wrong-pass', 'invalid'],
    ['inactive@example.com', 'Str0ng!pass', 'inactive'],
    ['google.owner@example.com', 'Str0ng!pass', 'sso'],
    ['unavailable@example.com', 'Str0ng!pass', 'unavailable'],
  ])('names why %s could not sign in', async (identifier, password, reason) => {
    const failure = await failureOf(loginWith(identifier, password))
    expect(failure).toBeInstanceOf(LoginFailure)
    expect((failure as LoginFailure).reason).toBe(reason)
  })

  it('locks after repeated wrong passwords and says when to try again', async () => {
    for (let attempt = 0; attempt < 4; attempt += 1) await failureOf(loginWith('owner@sunrisehomestay.vn', 'wrong'))
    const failure = (await failureOf(loginWith('owner@sunrisehomestay.vn', 'wrong'))) as LoginFailure
    expect(failure.reason).toBe('locked')
    expect(failure.retryAfterSeconds).toBeGreaterThan(0)
  })

  it.each([
    [401, 'SOMETHING_NEW', 'invalid'],
    [429, 'SOMETHING_NEW', 'rate-limited'],
    [500, 'SOMETHING_NEW', 'unavailable'],
    [418, 'SOMETHING_NEW', 'other'],
  ])('falls back on the status for an unknown %i code', async (status, code, reason) => {
    mockServer.use(http.post(endpoints.auth.login, () => HttpResponse.json({ code, message: 'Refused.' }, { status })))
    expect(((await failureOf(loginWith('owner@sunrisehomestay.vn'))) as LoginFailure).reason).toBe(reason)
  })

  it('says it is offline when the request never arrives', async () => {
    mockServer.use(http.post(endpoints.auth.login, () => HttpResponse.error()))
    expect(((await failureOf(loginWith('owner@sunrisehomestay.vn'))) as LoginFailure).reason).toBe('offline')
  })
})

describe('authService.register (PP-REG-S01, S02)', () => {
  it('creates a pending account and resolves where the link went', async () => {
    expect(await authService.register(registration)).toBe('new.owner@example.com')
    expect(db.pendingActivation.has('new.owner@example.com')).toBe(true)
  })

  it('falls back to the typed email when the reply has none', async () => {
    mockServer.use(http.post(endpoints.auth.register, () => new HttpResponse(null, { status: 201 })))
    expect(await authService.register(registration)).toBe('new.owner@example.com')
  })

  it('puts a taken email on the email field', async () => {
    const failure = (await failureOf(authService.register({ ...registration, email: 'taken@example.com' }))) as FormRejection
    expect(failure).toBeInstanceOf(FormRejection)
    expect(failure.fields).toEqual({ email: 'An account with this email already exists.' })
    expect(failure.reason).toBe('email-taken')
  })

  it('maps the wire’s field names onto the form’s', async () => {
    const failure = (await failureOf(authService.register({ ...registration, phone: '', countryOfResidence: '' }))) as FormRejection
    expect(failure.fields).toEqual({ phoneNumber: 'Required.', country: 'Required.' })
  })
})

describe('authService.activate (PP-REG-S03)', () => {
  it('confirms the email once, even when asked twice', async () => {
    let calls = 0
    mockServer.events.on('request:start', ({ request }) => {
      if (request.url.endsWith(endpoints.auth.activate)) calls += 1
    })
    const first = authService.activate('token-once')
    expect(authService.activate('token-once')).toBe(first)
    await first
    expect(calls).toBe(1)
    mockServer.events.removeAllListeners()
  })

  it.each([
    ['token-expired', 'expired'],
    ['token-used', 'used'],
    ['', 'invalid'],
  ])('names why the link %s failed', async (token, reason) => {
    const failure = await failureOf(authService.activate(token))
    expect(failure).toBeInstanceOf(ActivationFailure)
    expect((failure as ActivationFailure).reason).toBe(reason)
  })

  it('lets Try again send the link again when the service was down', async () => {
    mockServer.use(http.post(endpoints.auth.activate, () => HttpResponse.json({ code: 'SERVICE_UNAVAILABLE', message: 'Down' }, { status: 503 }), { once: true }))
    const failure = await failureOf(authService.activate('token-retry'))
    expect(failure).not.toBeInstanceOf(ActivationFailure)
    await expect(authService.activate('token-retry')).resolves.toBeUndefined()
  })
})

describe('authService.resendActivation and logout', () => {
  it('sends a new link and ends the session', async () => {
    await expect(authService.resendActivation('owner@example.com')).resolves.toBeUndefined()
    signInForNextRender()
    await authService.logout()
    expect(await authService.restoreSession()).toBeNull()
  })
})
