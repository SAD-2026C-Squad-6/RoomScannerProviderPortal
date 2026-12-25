import { ApiError, apiErrorFromResponse } from '@/shared/http/ApiError'

import { isCancelled, toSubmitFailure, toUserError } from '.'

describe('toUserError', () => {
  it.each([
    [new ApiError({ kind: 'network', code: 'NETWORK_ERROR', message: 'x' }), 'offline', true],
    [new ApiError({ kind: 'timeout', code: 'TIMEOUT', message: 'x' }), 'timeout', true],
    [new ApiError({ kind: 'aborted', code: 'ABORTED', message: 'x' }), 'cancelled', false],
    [apiErrorFromResponse(401, null), 'signed-out', false],
    [apiErrorFromResponse(403, null), 'forbidden', false],
    [apiErrorFromResponse(404, null), 'not-found', false],
    [apiErrorFromResponse(409, { code: 'STATE_CONFLICT', detail: 'Archived rooms cannot change.' }), 'conflict', false],
    [apiErrorFromResponse(429, null, 3), 'rate-limited', true],
    [apiErrorFromResponse(503, null), 'unavailable', true],
    [apiErrorFromResponse(500, { code: 'INTERNAL' }), 'server', true],
    [apiErrorFromResponse(413, { code: 'FILE_TOO_LARGE' }), 'file', false],
    [new Error('boom'), 'unknown', true],
  ])('%s → %s', (error, kind, retryable) => {
    const result = toUserError(error)
    expect(result.kind).toBe(kind)
    expect(result.retryable).toBe(retryable)
    expect(result.cause).toBe(error)
  })

  it('names the subject when it is missing', () => {
    expect(toUserError(apiErrorFromResponse(404, null), { subject: 'room' }).title).toBe('This room isn’t in your catalogue')
  })

  it('keeps conflict data for a stale version', () => {
    const error = apiErrorFromResponse(409, { code: 'STATE_CONFLICT', errors: { version: { code: 'STALE', message: 'changed' } }, current: { version: 3 } })
    const result = toUserError(error, { subject: 'room' })
    expect(result.kind).toBe('stale')
    expect(result.title).toBe('Someone saved this room while you were editing.')
    expect(result.current).toEqual({ version: 3 })
  })

  it('tells an unavailable sign-in apart from wrong details (PP-LOGIN-U06)', () => {
    const result = toUserError(apiErrorFromResponse(503, { code: 'AUTH_UNAVAILABLE', message: 'Breaker open' }))
    expect(result.title).toBe('Sign-in is unavailable right now')
    expect(result.retryable).toBe(true)
  })

  it('says how long to wait when rate limited', () => {
    expect(toUserError(apiErrorFromResponse(429, null, 1)).message).toBe('Wait 1 second and try again.')
    expect(toUserError(apiErrorFromResponse(429, null)).message).toBe('Wait a moment and try again.')
  })

  it('keeps the support reference', () => {
    expect(toUserError(apiErrorFromResponse(500, null, undefined, '4f9c2a71-0b3e')).reference).toBe('4f9c2a71-0b3e')
  })
})

describe('toSubmitFailure', () => {
  it('puts validation messages under their fields', () => {
    const error = apiErrorFromResponse(400, { code: 'VALIDATION_FAILED', errors: { name: { code: 'REQUIRED', message: 'Give the room a name.' } } })
    expect(toSubmitFailure(error)).toEqual({ fields: { name: 'Give the room a name.' } })
  })

  it('uses a form-level line for other failures', () => {
    expect(toSubmitFailure(apiErrorFromResponse(503, null))).toEqual({
      fields: {},
      message: 'The service isn’t answering. Try again in a minute. Nothing you entered is lost.',
    })
    expect(toSubmitFailure(apiErrorFromResponse(400, { message: 'Bad dates.' }))).toEqual({ fields: {}, message: 'Bad dates.' })
  })

  it('detects cancelled requests', () => {
    expect(isCancelled(new ApiError({ kind: 'aborted', code: 'ABORTED', message: 'x' }))).toBe(true)
    expect(isCancelled(new Error('x'))).toBe(false)
  })
})

describe('toFormRejection', () => {
  it('renames wire fields to form fields', async () => {
    const { toFormRejection, FormRejection } = await import('.')
    const error = apiErrorFromResponse(400, { code: 'INVALID_REQUEST', details: [{ field: 'residenceCountry', issue: 'Required.' }, { field: 'request', issue: 'Bad form.' }] })
    const rejection = toFormRejection(error, { fieldNames: { residenceCountry: 'country' } })
    expect(rejection).toBeInstanceOf(FormRejection)
    expect(toSubmitFailure(rejection)).toEqual({ fields: { country: 'Required.' }, message: 'Bad form.' })
  })

  it('maps known codes and leaves other failures alone', async () => {
    const { toFormRejection } = await import('.')
    const taken = toFormRejection(apiErrorFromResponse(409, { code: 'EMAIL_TAKEN', message: 'x' }), {
      codes: { EMAIL_TAKEN: { field: 'email', message: 'An account with this email already exists.', reason: 'email-taken' } },
    })
    expect(taken).toMatchObject({ fields: { email: 'An account with this email already exists.' }, reason: 'email-taken' })
    const down = apiErrorFromResponse(503, null)
    expect(toFormRejection(down)).toBe(down)
  })
})
