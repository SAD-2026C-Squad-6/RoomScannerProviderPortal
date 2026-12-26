import { endpoints } from '@/config/endpoints'
import { env } from '@/config/env'
import { db } from '@/mocks'
import { FormRejection } from '@/shared/errors'
import { http, HttpResponse, mockServer, setupMockApi } from '@/test/mockApi'

import { GoogleFailure } from '../errors'
import type { BusinessDetails } from '../types'
import { googleAuthService } from './googleAuthService'

setupMockApi()

const details: BusinessDetails = { companyName: 'Lotus Stay', phone: { dialCode: '+66', number: '812345678' }, countryOfResidence: 'TH', address: '9 Nimman Rd, Chiang Mai' }
const failureOf = (promise: Promise<unknown>) => promise.then(() => null, (error: unknown) => error)
const mutableEnv = env as { apiMock: boolean; gatewayUrl: string }

describe('googleAuthService (PP-REG-U01, U02, PP-LOGIN-U01)', () => {
  const original = { ...env }
  afterEach(() => Object.assign(mutableEnv, original))

  it('sends Continue with Google to the gateway, or straight back in mock mode', () => {
    Object.assign(mutableEnv, { apiMock: false, gatewayUrl: 'https://gateway.example.com' })
    expect(googleAuthService.signInUrl('sign-in')).toBe('https://gateway.example.com/api/v1/auth/sso/google')
    mutableEnv.apiMock = true
    expect(googleAuthService.signInUrl('sign-in')).toBe('/auth/sso/callback?code=mock-returning')
    expect(googleAuthService.signInUrl('sign-up')).toBe('/auth/sso/callback?code=mock-new')
  })

  it('signs a returning Google host in, and spends each code once', async () => {
    const first = googleAuthService.exchange('code-returning-1')
    expect(googleAuthService.exchange('code-returning-1')).toBe(first)
    const result = await first
    expect(result.kind).toBe('signed-in')
    if (result.kind === 'signed-in') expect(result.session.user).toMatchObject({ email: 'owner.google@gmail.com', authMethod: 'GOOGLE' })
    expect(googleAuthService.pendingSignup()).toBeNull()
  })

  it('keeps a new host’s sign-up ticket for the complete-profile step, until cancelled', async () => {
    const result = await googleAuthService.exchange('code-new-1')
    expect(result).toMatchObject({ kind: 'signup-required', signup: { ticket: 'ticket-code-new-1', email: 'new.host@gmail.com' } })
    expect(googleAuthService.pendingSignup()).toMatchObject({ ticket: 'ticket-code-new-1' })
    googleAuthService.cancelSignup()
    expect(googleAuthService.pendingSignup()).toBeNull()
  })

  it('forgets a ticket that has run out or is unreadable', () => {
    sessionStorage.setItem('rs-google-signup', JSON.stringify({ ticket: 't', email: 'a@b.c', expiresAt: Date.now() - 1 }))
    expect(googleAuthService.pendingSignup()).toBeNull()
    sessionStorage.setItem('rs-google-signup', '{not json')
    expect(googleAuthService.pendingSignup()).toBeNull()
  })

  it('calls an expired code expired, and lets a code be tried again after an outage', async () => {
    expect(await failureOf(googleAuthService.exchange('code-expired-1'))).toBeInstanceOf(GoogleFailure)
    mockServer.use(http.post(endpoints.auth.googleExchange, () => HttpResponse.json({ code: 'SERVICE_UNAVAILABLE', message: 'Down' }, { status: 503 }), { once: true }))
    const outage = await failureOf(googleAuthService.exchange('code-returning-2'))
    expect(outage).not.toBeInstanceOf(GoogleFailure)
    expect((await googleAuthService.exchange('code-returning-2')).kind).toBe('signed-in')
  })

  it('finishes a Google sign-up with the business details', async () => {
    await googleAuthService.exchange('code-new-2')
    const session = await googleAuthService.completeSignup('ticket-code-new-2', details)
    expect(session.user).toMatchObject({ email: 'new.host@gmail.com', authMethod: 'GOOGLE' })
    expect(db.profile).toMatchObject({ companyName: 'Lotus Stay', country: 'TH', phoneDialCode: '+66', phoneNumber: '812345678' })
    expect(googleAuthService.pendingSignup()).toBeNull()
  })

  it('explains an expired ticket and maps missing fields onto the form', async () => {
    const expired = (await failureOf(googleAuthService.completeSignup('ticket-expired', details))) as FormRejection
    expect(expired).toBeInstanceOf(FormRejection)
    expect(expired).toMatchObject({ reason: 'expired', formMessage: 'This sign-up step expired. Continue with Google again.' })
    const missing = (await failureOf(googleAuthService.completeSignup('ticket-ok', { ...details, phone: { dialCode: '', number: '' }, countryOfResidence: '' }))) as FormRejection
    expect(missing.fields).toEqual({ phoneNumber: 'Required.', country: 'Required.' })
  })
})
