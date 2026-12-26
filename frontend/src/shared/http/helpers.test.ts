import { ApiError, ApiErrorCode, apiErrorFromResponse } from './ApiError'
import { isSafeToRetry, isTransient, parseRetryAfter, retryDelayMs } from './retryPolicy'
import { buildUrl } from './url'

describe('apiErrorFromResponse', () => {
  it('reads the contract envelope and drops malformed details', () => {
    const error = apiErrorFromResponse(409, {
      code: 'IMAGE_LIMIT_REACHED',
      message: 'This room already has ten images.',
      details: [{ field: 'file', issue: 'Remove an image first.' }, { field: 'oops' }, 'junk'],
    })
    expect(error).toMatchObject({
      code: 'IMAGE_LIMIT_REACHED',
      message: 'This room already has ten images.',
      issues: [{ field: 'file', issue: 'Remove an image first.' }],
    })
    expect(error.isVersionConflict).toBe(false)
  })

  it('maps upload statuses to contract codes when the body is not an envelope', () => {
    expect(apiErrorFromResponse(413, undefined).code).toBe('PAYLOAD_TOO_LARGE')
    expect(apiErrorFromResponse(415, 'nginx').code).toBe('UNSUPPORTED_MEDIA_TYPE')
    expect(apiErrorFromResponse(500, null).code).toBe('SERVICE_UNAVAILABLE')
    expect(apiErrorFromResponse(418, null).code).toBe('HTTP_418')
  })

  it('keeps Retry-After', () => {
    expect(apiErrorFromResponse(429, {}, 5).retryAfterSeconds).toBe(5)
  })

  it('maps a bare 403 and 409 to generic codes', () => {
    expect(apiErrorFromResponse(403, null).code).toBe(ApiErrorCode.FORBIDDEN)
    expect(apiErrorFromResponse(409, 'nginx').code).toBe(ApiErrorCode.CONFLICT)
  })
})

describe('ApiError flags', () => {
  it('treats 502, 503, 504, network failures and timeouts as unavailable, and nothing else', () => {
    for (const status of [502, 503, 504]) expect(apiErrorFromResponse(status, null).isUnavailable).toBe(true)
    for (const status of [400, 401, 404, 409, 429, 500]) expect(apiErrorFromResponse(status, null).isUnavailable).toBe(false)
    expect(new ApiError({ kind: 'network', code: ApiErrorCode.NETWORK_ERROR, message: '' }).isUnavailable).toBe(true)
    expect(new ApiError({ kind: 'timeout', code: ApiErrorCode.TIMEOUT, message: '' }).isUnavailable).toBe(true)
    expect(new ApiError({ kind: 'aborted', code: ApiErrorCode.ABORTED, message: '' }).isUnavailable).toBe(false)
  })

  it('flags a version conflict only when the server says so, by code or by an error on version', () => {
    expect(apiErrorFromResponse(409, { code: 'VERSION_CONFLICT', message: 'Stale.' }).isVersionConflict).toBe(true)
    expect(apiErrorFromResponse(409, undefined).isVersionConflict).toBe(false)
    expect(apiErrorFromResponse(409, undefined).isConflict).toBe(true)
    // Account sends no code, only the field at fault.
    const outdated = { errors: { version: { code: 'OUTDATED', message: 'This is not the latest version' } } }
    const occupied = { errors: { phoneNumber: { code: 'OCCUPIED', message: 'Phone number has already been registered' } } }
    expect(apiErrorFromResponse(409, outdated).isVersionConflict).toBe(true)
    expect(apiErrorFromResponse(409, occupied).isVersionConflict).toBe(false)
  })
})

describe('retry helpers', () => {
  it('only treats GET or explicitly idempotent requests as safe to resend', () => {
    expect(isSafeToRetry('GET')).toBe(true)
    expect(isSafeToRetry('POST')).toBe(false)
    expect(isSafeToRetry('PUT')).toBe(false)
    expect(isSafeToRetry('POST', true)).toBe(true)
  })

  it.each([
    ['network error', new ApiError({ kind: 'network', code: ApiErrorCode.NETWORK_ERROR, message: '' }), true],
    ['timeout', new ApiError({ kind: 'timeout', code: ApiErrorCode.TIMEOUT, message: '' }), true],
    ['caller abort', new ApiError({ kind: 'aborted', code: ApiErrorCode.ABORTED, message: '' }), false],
    ['502', apiErrorFromResponse(502, null), true],
    ['503', apiErrorFromResponse(503, null), true],
    ['504', apiErrorFromResponse(504, null), true],
    ['500', apiErrorFromResponse(500, null), false],
    ['503 AUTH_UNAVAILABLE', apiErrorFromResponse(503, { code: 'AUTH_UNAVAILABLE', message: 'x' }), false],
    ['503 with Retry-After 10 s (at the cap)', apiErrorFromResponse(503, null, 10), true],
    ['503 with Retry-After 11 s', apiErrorFromResponse(503, null, 11), false],
    ['502 with Retry-After 60 s', apiErrorFromResponse(502, null, 60), false],
    ['429 with Retry-After 10 s', apiErrorFromResponse(429, null, 10), true],
    ['429 with Retry-After 11 s', apiErrorFromResponse(429, null, 11), false],
    ['429 without Retry-After', apiErrorFromResponse(429, null), false],
    ['404', apiErrorFromResponse(404, null), false],
  ])('isTransient: %s → %s', (_label, error, expected) => {
    expect(isTransient(error)).toBe(expected)
  })

  it('parses Retry-After as seconds or an HTTP date', () => {
    expect(parseRetryAfter('5')).toBe(5)
    expect(parseRetryAfter(new Date(10_000).toUTCString(), 0)).toBe(10)
    expect(parseRetryAfter(null)).toBeUndefined()
    expect(parseRetryAfter('soon')).toBeUndefined()
  })

  it('prefers Retry-After, then the fixed schedule, then capped backoff', () => {
    const plain = apiErrorFromResponse(503, {})
    expect(retryDelayMs(0, apiErrorFromResponse(429, {}, 2), { schedule: [1000] })).toBe(2000)
    expect(retryDelayMs(1, plain, { schedule: [1000, 3000, 9000] })).toBe(3000)
    expect(retryDelayMs(7, plain, { schedule: [1000, 3000, 9000] })).toBe(9000)
    expect(retryDelayMs(5, plain, { random: () => 1 })).toBe(3000)
  })
})

describe('buildUrl', () => {
  it('skips empty values and handles a same-origin (empty) gateway', () => {
    expect(buildUrl('', '/api/v1/search', { term: '', cityId: 'dn', guests: 2, cursor: null })).toBe('/api/v1/search?cityId=dn&guests=2')
  })
})

describe('apiErrorFromResponse with Problem Details', () => {
  const problem = {
    title: 'Conflict',
    status: 409,
    detail: 'The branch cannot be saved in its current state.',
    code: 'STATE_CONFLICT',
    errors: { version: { code: 'STALE', message: 'The branch was changed since you read it' } },
    current: { branchId: 'b1', version: 2 },
  }

  it('reads detail, errors and current', () => {
    const error = apiErrorFromResponse(409, problem)
    expect(error.code).toBe('STATE_CONFLICT')
    expect(error.message).toBe('The branch cannot be saved in its current state.')
    expect(error.issues).toEqual([{ field: 'version', issue: 'The branch was changed since you read it', code: 'STALE' }])
    expect(error.fieldErrors).toEqual({ version: 'The branch was changed since you read it' })
    expect(error.isVersionConflict).toBe(true)
    expect(error.current).toEqual({ branchId: 'b1', version: 2 })
  })

  it('treats a state conflict without a version error as a plain conflict', () => {
    const error = apiErrorFromResponse(409, { code: 'STATE_CONFLICT', detail: 'Archived rooms cannot change.' })
    expect(error.isVersionConflict).toBe(false)
    expect(error.isConflict).toBe(true)
  })

  it('accepts string field errors and keeps the reference', () => {
    const error = apiErrorFromResponse(400, { code: 'VALIDATION_FAILED', errors: { name: 'must not be blank', blank: '' } }, undefined, 'ref-1')
    expect(error.fieldErrors).toEqual({ name: 'must not be blank' })
    expect(error.reference).toBe('ref-1')
    expect(apiErrorFromResponse(500, { code: 'INTERNAL', correlationId: '4f9c2a71' }).reference).toBe('4f9c2a71')
  })
})
