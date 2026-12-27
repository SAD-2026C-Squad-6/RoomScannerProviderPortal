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
  phone: { dialCode: '+84', number: '912345678' },
  countryOfResidence: 'VN',
  companyName: 'Lotus Stay',
  address: '9 Le Loi, Hue',
  password: 'Str0ng!pass',
  repeatPassword: 'Str0ng!pass',
}

const failureOf = (promise: Promise<unknown>) => promise.then(() => null, (error: unknown) => error)
const loginWith = (identifier: string, password = 'Str0ng!pass') => authService.login({ identifierType: 'EMAIL', identifier, password })

describe('authService.restoreSession (PP-LOGIN-M02)', () => {
  it('resolves null when there is no session to restore', async () => {
    expect(await authService.restoreSession()).toBeNull()
  })

  it('restores the user from the profile, read with the new token', async () => {
    signInForNextRender('desk@sunrise.vn')
    const session = await authService.restoreSession()
    expect(session?.accessToken).toBeTruthy()
    expect(session).toMatchObject({
      expiresIn: 900,
      user: { id: db.profile.id, email: 'desk@sunrise.vn', companyName: 'Sunrise Homestay', countryOfResidence: 'VN', authMethod: 'LOCAL', role: 'PROVIDER' },
    })
  })

  it('rejects when the profile can’t be read, so the app can offer a retry', async () => {
    signInForNextRender()
    mockServer.use(http.get(endpoints.account.me, () => HttpResponse.json({ status: 500 }, { status: 500 })))
    expect(await failureOf(authService.restoreSession())).toMatchObject({ status: 500 })
  })

  it('rejects when the sign-in service can’t be reached, so the app can offer a retry', async () => {
    mockServer.use(http.post(endpoints.auth.refresh, () => HttpResponse.json({ code: 'SERVICE_UNAVAILABLE', message: 'Down' }, { status: 503 })))
    expect(await failureOf(authService.restoreSession())).toMatchObject({ status: 503 })
  })
})

describe('authService.login (PP-LOGIN-S01)', () => {
  it('signs in and maps the user', async () => {
    const session = await loginWith('owner@sunrise.vn')
    expect(session.accessToken).toBeTruthy()
    expect(session.user).toMatchObject({ email: 'owner@sunrise.vn', companyName: 'Sunrise Homestay', countryOfResidence: 'VN', authMethod: 'LOCAL', role: 'PROVIDER' })
    expect(session.expiresIn).toBe(900)
  })

  it('does not blame the password when the profile can’t be read afterwards', async () => {
    mockServer.use(http.get(endpoints.account.me, () => HttpResponse.json({ status: 401 }, { status: 401 })))
    expect(((await failureOf(loginWith('owner@sunrise.vn'))) as LoginFailure).reason).toBe('other')
  })

  it.each([
    ['owner@sunrisehomestay.vn', 'wrong-pass', 'invalid'],
    ['inactive@example.com', 'Str0ng!pass', 'inactive'],
    ['unavailable@example.com', 'Str0ng!pass', 'unavailable'],
  ])('names why %s could not sign in', async (identifier, password, reason) => {
    const failure = await failureOf(loginWith(identifier, password))
    expect(failure).toBeInstanceOf(LoginFailure)
    expect((failure as LoginFailure).reason).toBe(reason)
  })

  it('locks after repeated wrong passwords, without a time to wait', async () => {
    for (let attempt = 0; attempt < 4; attempt += 1) await failureOf(loginWith('owner@sunrisehomestay.vn', 'wrong'))
    const failure = (await failureOf(loginWith('owner@sunrisehomestay.vn', 'wrong'))) as LoginFailure
    expect(failure.reason).toBe('locked')
    expect(failure.retryAfterSeconds).toBeUndefined()
  })

  it('tells the gateway’s rate limit apart from a locked account by its Retry-After', async () => {
    const failure = (await failureOf(loginWith('busy@example.com'))) as LoginFailure
    expect(failure).toMatchObject({ reason: 'rate-limited', retryAfterSeconds: 5 })
  })

  it('puts a malformed email or phone on the form’s field', async () => {
    const errors = { email: { code: 'INVALID_FORMAT', message: 'Invalid email format' } }
    mockServer.use(http.post(endpoints.auth.login, () => HttpResponse.json({ status: 400, detail: 'Some fields are invalid.', errors }, { status: 400 })))
    const failure = await failureOf(loginWith('a@b'))
    expect(failure).toBeInstanceOf(FormRejection)
    expect((failure as FormRejection).fields).toEqual({ identifier: 'Invalid email format' })
  })

  it.each([
    [401, 'invalid'],
    [403, 'inactive'],
    [429, 'locked'],
    [500, 'unavailable'],
    [503, 'unavailable'],
    [418, 'other'],
  ])('reads a %i as "%s"', async (status, reason) => {
    mockServer.use(http.post(endpoints.auth.login, () => HttpResponse.json({ status, detail: 'Refused.' }, { status })))
    expect(((await failureOf(loginWith('owner@sunrisehomestay.vn'))) as LoginFailure).reason).toBe(reason)
  })

  it('says it is offline when the request never arrives', async () => {
    mockServer.use(http.post(endpoints.auth.login, () => HttpResponse.error()))
    expect(((await failureOf(loginWith('owner@sunrisehomestay.vn'))) as LoginFailure).reason).toBe('offline')
  })
})

describe('authService.register (PP-REG-S01, S02)', () => {
  it('creates a pending account', async () => {
    await expect(authService.register(registration)).resolves.toBeUndefined()
    expect(db.pendingActivation.has('new.owner@example.com')).toBe(true)
  })

  it('puts a taken email on the email field', async () => {
    const failure = (await failureOf(authService.register({ ...registration, email: 'taken@example.com' }))) as FormRejection
    expect(failure).toBeInstanceOf(FormRejection)
    expect(failure.fields).toEqual({ email: 'An account with this email already exists.' })
    expect(failure.reason).toBe('email-taken')
  })

  it('puts a taken phone number on the phone field, beside a taken email', async () => {
    const phone = { dialCode: '+84', number: '999000111' }
    const phoneOnly = (await failureOf(authService.register({ ...registration, phone }))) as FormRejection
    expect(phoneOnly.fields).toEqual({ phoneNumber: 'Another account already uses this phone number.' })
    expect(phoneOnly.reason).toBeUndefined()
    const both = (await failureOf(authService.register({ ...registration, phone, email: 'taken@example.com' }))) as FormRejection
    expect(Object.keys(both.fields)).toEqual(['email', 'phoneNumber'])
    expect(both.reason).toBe('email-taken')
  })

  it('maps the wire’s field names onto the form’s', async () => {
    const failure = (await failureOf(authService.register({ ...registration, phone: { dialCode: '', number: '912345678' }, countryOfResidence: '' }))) as FormRejection
    expect(failure.fields).toEqual({ phoneNumber: 'Required', country: 'Required' })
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

  it.each(['token-expired', ''])('says the link "%s" doesn’t work', async (token) => {
    expect(await failureOf(authService.activate(token))).toBeInstanceOf(ActivationFailure)
  })

  it('lets Try again send the link again when the service was down', async () => {
    mockServer.use(http.post(endpoints.auth.activate, () => HttpResponse.json({ code: 'SERVICE_UNAVAILABLE', message: 'Down' }, { status: 503 }), { once: true }))
    const failure = await failureOf(authService.activate('token-retry'))
    expect(failure).not.toBeInstanceOf(ActivationFailure)
    await expect(authService.activate('token-retry')).resolves.toBeUndefined()
  })
})

describe('authService.resendActivation and logout', () => {
  it('asks for a new link by email or by phone', async () => {
    const sent: unknown[] = []
    mockServer.use(
      http.post(endpoints.auth.resendActivation, async ({ request }) => {
        sent.push(await request.json())
        return new HttpResponse(null, { status: 204 })
      }),
    )
    await authService.resendActivation('owner@example.com')
    await authService.resendActivation('+84912345678')
    expect(sent).toEqual([{ email: 'owner@example.com' }, { phoneDialCode: '+84', phoneNumber: '912345678' }])
  })

  it('sends a new link and ends the session', async () => {
    await expect(authService.resendActivation('owner@example.com')).resolves.toBeUndefined()
    signInForNextRender()
    await authService.logout()
    expect(await authService.restoreSession()).toBeNull()
  })

  it('tries signing out again after a passing failure', async () => {
    const answers = [503, 204]
    mockServer.use(http.post('/api/v1/auth/sign-out', () => new HttpResponse(null, { status: answers.shift() })))
    await expect(authService.logout()).resolves.toBeUndefined()
    expect(answers).toEqual([])
  })
})
