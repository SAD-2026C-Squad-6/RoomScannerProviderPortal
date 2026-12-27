import { endpoints } from '@/config/endpoints'
import { env } from '@/config/env'
import { FormRejection } from '@/shared/errors'
import { http, HttpResponse, mockServer, setupMockApi } from '@/test/mockApi'

import { GoogleFailure } from '../errors'
import type { BusinessDetails } from '../types'
import { googleAuthService } from './googleAuthService'

setupMockApi()

const details: BusinessDetails = { companyName: 'Lotus Stay', phone: { dialCode: '+66', number: '812345678' }, countryOfResidence: 'TH', address: '9 Nimman Rd, Chiang Mai' }
const failureOf = (promise: Promise<unknown>) => promise.then(() => null, (error: unknown) => error)
const mutableEnv = env as { apiMock: boolean; googleClientId: string }

describe('googleAuthService (PP-REG-U01, U02, PP-LOGIN-U01)', () => {
  const original = { ...env }
  afterEach(() => Object.assign(mutableEnv, original))

  it('sends Continue with Google to Google, or straight back in mock mode', () => {
    Object.assign(mutableEnv, { apiMock: false, googleClientId: 'my-client-id' })
    const url = new URL(googleAuthService.signInUrl('sign-in', 'abc'))
    expect(url.origin + url.pathname).toBe('https://accounts.google.com/o/oauth2/v2/auth')
    expect(Object.fromEntries(url.searchParams)).toEqual({
      client_id: 'my-client-id',
      redirect_uri: `${window.location.origin}/auth/google/callback`,
      response_type: 'code',
      scope: 'openid email',
      state: 'abc',
      prompt: 'select_account',
    })
    mutableEnv.apiMock = true
    expect(googleAuthService.signInUrl('sign-in', 'abc')).toBe('/auth/google/callback?code=mock-returning&state=abc')
    expect(googleAuthService.signInUrl('sign-up', 'abc')).toBe('/auth/google/callback?code=mock-new&state=abc')
  })

  it('only knows a return with the state it saved', () => {
    const state = googleAuthService.createState()
    expect(state).toMatch(/^[0-9a-f]{32}$/)
    expect(googleAuthService.createState()).not.toBe(state)
    expect(googleAuthService.matchesSavedState(null)).toBe(false)
    googleAuthService.saveState(state)
    expect(googleAuthService.matchesSavedState(state)).toBe(true)
    expect(googleAuthService.matchesSavedState('other')).toBe(false)
    expect(googleAuthService.matchesSavedState(null)).toBe(false)
  })

  it('signs a returning Google host in, and spends each code once', async () => {
    const first = googleAuthService.exchange('code-returning-1')
    expect(googleAuthService.exchange('code-returning-1')).toBe(first)
    const result = await first
    expect(result.kind).toBe('signed-in')
    if (result.kind === 'signed-in') expect(result.session.user).toMatchObject({ email: 'owner.google@gmail.com', authMethod: 'GOOGLE' })
    expect(googleAuthService.pendingSignup()).toBeNull()
  })

  it('keeps a new host’s sign-up for the complete-profile step, until cancelled', async () => {
    const result = await googleAuthService.exchange('code-new-1')
    expect(result).toMatchObject({ kind: 'signup-required', signup: { registrationToken: 'token-code-new-1', email: 'new.host@gmail.com' } })
    expect(googleAuthService.pendingSignup()).toMatchObject({ registrationToken: 'token-code-new-1' })
    googleAuthService.cancelSignup()
    expect(googleAuthService.pendingSignup()).toBeNull()
  })

  it('forgets a sign-up that has run out or is unreadable', () => {
    sessionStorage.setItem('rs-google-signup', JSON.stringify({ registrationToken: 't', email: 'a@b.c', expiresAt: Date.now() - 1 }))
    expect(googleAuthService.pendingSignup()).toBeNull()
    sessionStorage.setItem('rs-google-signup', '{not json')
    expect(googleAuthService.pendingSignup()).toBeNull()
  })

  it('says why a code can’t be used, and lets a code be tried again after an outage', async () => {
    expect(await failureOf(googleAuthService.exchange('code-expired-1'))).toMatchObject({ name: 'GoogleFailure', reason: 'expired' })
    expect(await failureOf(googleAuthService.exchange('code-taken-1'))).toMatchObject({ name: 'GoogleFailure', reason: 'email-taken' })
    mockServer.use(http.post(endpoints.auth.googleSignIn, () => HttpResponse.json({ status: 503, title: 'Service Unavailable', detail: 'Down' }, { status: 503 }), { once: true }))
    const outage = await failureOf(googleAuthService.exchange('code-returning-2'))
    expect(outage).not.toBeInstanceOf(GoogleFailure)
    expect((await googleAuthService.exchange('code-returning-2')).kind).toBe('signed-in')
  })

  it('sends the code only once when just the profile could not be read', async () => {
    let sent = 0
    mockServer.events.on('request:start', ({ request }) => {
      if (request.url.endsWith(endpoints.auth.googleSignIn)) sent += 1
    })
    mockServer.use(http.get(endpoints.account.me, () => HttpResponse.json({ status: 503, title: 'Service Unavailable', detail: 'Down' }, { status: 503 })))
    expect(await failureOf(googleAuthService.exchange('code-returning-3'))).not.toBeInstanceOf(GoogleFailure)
    mockServer.resetHandlers()
    expect((await googleAuthService.exchange('code-returning-3')).kind).toBe('signed-in')
    expect(sent).toBe(1)
    mockServer.events.removeAllListeners()
  })

  it('finishes a Google sign-up with the business details', async () => {
    let sent: unknown
    mockServer.events.on('request:start', async ({ request }) => {
      if (request.url.endsWith(endpoints.auth.googleRegister)) sent = await request.clone().json()
    })
    await googleAuthService.exchange('code-new-2')
    await googleAuthService.completeSignup('token-code-new-2', details)
    expect(sent).toEqual({
      registrationToken: 'token-code-new-2',
      phoneDialCode: '+66',
      phoneNumber: '812345678',
      country: 'TH',
      companyName: 'Lotus Stay',
      address: '9 Nimman Rd, Chiang Mai',
    })
    expect(googleAuthService.pendingSignup()).toBeNull()
    mockServer.events.removeAllListeners()
  })

  it('explains an expired sign-up, and a taken phone number or email', async () => {
    const refusal = async (token: string, number = '812345678') =>
      (await failureOf(googleAuthService.completeSignup(token, { ...details, phone: { dialCode: '+66', number } }))) as FormRejection
    expect(await refusal('token-expired')).toMatchObject({ reason: 'expired', formMessage: 'This sign-up step expired. Continue with Google again.' })
    const phone = await refusal('token-ok', '999111222')
    expect(phone.fields).toEqual({ phoneNumber: 'Another account already uses this phone number.' })
    expect(phone.formMessage).toBeUndefined()
    const email = await refusal('token-late')
    expect(email.fields).toEqual({})
    expect(email.formMessage).toBe('An account with this email already exists. Cancel, then sign in instead.')
  })

  it('puts missing details on their fields and keeps the sign-up to try again', async () => {
    await googleAuthService.exchange('code-new-3')
    const missing = (await failureOf(googleAuthService.completeSignup('token-ok', { ...details, phone: { dialCode: '', number: '' }, countryOfResidence: '' }))) as FormRejection
    expect(missing.fields).toEqual({ phoneNumber: 'Required', country: 'Required' })
    expect(googleAuthService.pendingSignup()).not.toBeNull()
  })
})
