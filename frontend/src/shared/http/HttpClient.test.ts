import { endpoints, requestPolicies } from '@/config/endpoints'
import type { SessionBridgeEvent } from '@/state'

import { ApiError, ApiErrorCode } from './ApiError'
import { HttpClient, type SessionPort } from './HttpClient'

type FetchArgs = [input: RequestInfo | URL, init?: RequestInit]

const roomId = 'b8293794-b070-4702-803b-9a9503bdcb04'

function json(body: unknown, status = 200, headers: Record<string, string> = {}) {
  return new Response(body === undefined ? null : JSON.stringify(body), {
    status,
    headers: { 'content-type': 'application/json', ...headers },
  })
}

/** A 200 whose JSON body starts arriving, then stalls until the request's signal aborts. */
function stalledBody(init: RequestInit) {
  const body = new ReadableStream<Uint8Array>({
    start(controller) {
      controller.enqueue(new TextEncoder().encode('{"items":'))
      init.signal?.addEventListener('abort', () => controller.error(new DOMException('Aborted', 'AbortError')))
    },
  })
  return new Response(body, { status: 200, headers: { 'content-type': 'application/json' } })
}

/** Contract ApiError envelope. */
const apiError = (code: string, message: string, details: { field: string; issue: string }[] = []) => ({
  code,
  message,
  details,
})

function fakeSession(initialToken: string | null = 'token-1') {
  let token = initialToken
  let expiring = false
  const events: SessionBridgeEvent[] = []
  const session: SessionPort & { setExpiring(v: boolean): void; events: SessionBridgeEvent[] } = {
    getAccessToken: () => token,
    isAccessTokenExpiring: () => expiring,
    setAccessToken: (value) => {
      token = value
      expiring = false
    },
    notify: (event) => {
      events.push(event)
      if (event.type === 'expired') token = null
    },
    setExpiring: (value) => {
      expiring = value
    },
    events,
  }
  return session
}

function setup(responder: (url: string, init: RequestInit) => Response | Promise<Response>, origin = '') {
  const session = fakeSession()
  const fetchMock = vi.fn(async (...[input, init]: FetchArgs) => responder(String(input), init ?? {}))
  const sleep = vi.fn(async (_ms: number, _signal?: AbortSignal) => {})
  const client = new HttpClient({
    origin,
    session,
    refreshPath: endpoints.auth.refresh,
    accessTokenSeconds: 900,
    noRefreshPaths: [endpoints.auth.login],
    credentialedPathPrefix: '/api/v1/auth/',
    fetch: fetchMock as unknown as typeof fetch,
    sleep,
    random: () => 1,
  })
  const headersOf = (call: number) => new Headers(fetchMock.mock.calls[call]?.[1]?.headers)
  const urlOf = (call: number) => String(fetchMock.mock.calls[call]?.[0])
  return { client, session, fetchMock, sleep, headersOf, urlOf }
}

describe('http client — requests', () => {
  it('joins the gateway origin and contract path and sends only the contract headers', async () => {
    const page = { items: [], nextCursor: null }
    const { client, fetchMock, headersOf, urlOf } = setup(() => json(page), 'https://gw.example.com/')

    const data = await client.get(endpoints.catalogue.rooms, {
      query: { branchId: 'a5de', status: 'ACTIVE', cursor: undefined, limit: 20 },
    })

    expect(data).toEqual(page)
    expect(urlOf(0)).toBe('https://gw.example.com/api/v1/catalogue/rooms?branchId=a5de&status=ACTIVE&limit=20')
    expect([...headersOf(0).keys()].map((k) => k.toLowerCase()).sort()).toEqual(['accept', 'authorization'])
    expect(headersOf(0).get('Authorization')).toBe('Bearer token-1')
    expect(fetchMock.mock.calls[0]?.[1]?.credentials).toBe('same-origin')
  })

  it('repeats array params (amenities) and keeps comma lists as one value (ratings scope)', async () => {
    const { client, urlOf } = setup(() => json({}))
    await client.get(endpoints.search, { query: { cityId: 'dn', amenities: ['FREE_WIFI', 'KITCHEN'] } })
    await client.get(endpoints.ratings, { query: { scope: ['OVERALL', 'SERVICE'].join(',') } })

    expect(urlOf(0)).toBe('/api/v1/search?cityId=dn&amenities=FREE_WIFI&amenities=KITCHEN')
    expect(urlOf(1)).toBe('/api/v1/ratings?scope=OVERALL%2CSERVICE')
  })

  it('encodes path parameters in endpoint builders', () => {
    expect(endpoints.catalogue.roomImage('r/1', 'i 2')).toBe('/api/v1/catalogue/rooms/r%2F1/images/i%202')
  })

  it('sends a PATCH body as JSON with the version inside it', async () => {
    const { client, fetchMock, headersOf } = setup(() => json({ roomId, version: 4 }))
    await client.patch(endpoints.catalogue.room(roomId), { capacity: 3, version: 3 })

    const init = fetchMock.mock.calls[0]?.[1]
    expect(init?.method).toBe('PATCH')
    expect(init?.body).toBe('{"capacity":3,"version":3}')
    expect(headersOf(0).get('Content-Type')).toBe('application/json')
    expect(headersOf(0).get('If-Match')).toBeNull()
  })

  it('passes multipart uploads through without forcing a content type', async () => {
    const { client, fetchMock, headersOf } = setup(() => json({ roomId, images: [], version: 4 }, 201))
    const form = new FormData()
    form.append('file', new Blob(['jpg'], { type: 'image/jpeg' }), 'room.jpg')

    await client.post(endpoints.catalogue.roomImages(roomId), form, requestPolicies.imageUpload)

    expect(fetchMock.mock.calls[0]?.[1]?.body).toBe(form)
    expect(headersOf(0).get('Content-Type')).toBeNull()
  })

  it('exposes the status when it matters (archive 200 vs 202)', async () => {
    const { client } = setup(() => json({ roomId, status: 'ARCHIVE_PENDING' }, 202))
    const response = await client.request('POST', endpoints.catalogue.archiveRoom(roomId), requestPolicies.archiveRoom)
    expect(response.status).toBe(202)
    expect(response.data).toMatchObject({ status: 'ARCHIVE_PENDING' })
  })

  it('omits the token for public calls and sends cookies to auth endpoints', async () => {
    const { client, fetchMock, headersOf } = setup(() => json({ ok: true }))
    await client.post(endpoints.auth.register, { email: 'a@b.co' }, { auth: false })
    expect(headersOf(0).get('Authorization')).toBeNull()
    expect(fetchMock.mock.calls[0]?.[1]?.credentials).toBe('include')
  })

  it('returns undefined for 204 No Content', async () => {
    const { client } = setup(() => new Response(null, { status: 204 }))
    await expect(client.delete(endpoints.catalogue.roomImage(roomId, 'img'))).resolves.toBeUndefined()
  })
})

describe('http client — errors', () => {
  it('maps the contract error envelope and its details', async () => {
    const { client } = setup(() =>
      json(apiError('INVALID_REQUEST', 'Invalid field value.', [{ field: 'name', issue: 'Enter a room name.' }]), 422),
    )
    const error = await client.post(endpoints.catalogue.branchRooms('a5de'), {}).catch((e: unknown) => e)

    expect(error).toBeInstanceOf(ApiError)
    expect(error).toMatchObject({
      kind: 'http',
      status: 422,
      code: ApiErrorCode.INVALID_REQUEST,
      message: 'Invalid field value.',
      issues: [{ field: 'name', issue: 'Enter a room name.' }],
      fieldErrors: { name: 'Enter a room name.' },
    })
    expect((error as ApiError).isValidation).toBe(true)
  })

  it('flags a stale version as a version conflict', async () => {
    const { client } = setup(() => json(apiError('VERSION_CONFLICT', 'The room changed. Reload and try again.'), 409))
    const error = (await client.patch(endpoints.catalogue.room(roomId), { name: 'x', version: 1 }).catch((e: unknown) => e)) as ApiError
    expect(error.isConflict).toBe(true)
    expect(error.isVersionConflict).toBe(true)
  })

  it('falls back to a readable code and message for non-envelope bodies', async () => {
    const { client } = setup(() => new Response('<html>Bad gateway</html>', { status: 404, headers: { 'content-type': 'text/html' } }))
    await expect(client.get(endpoints.catalogue.room(roomId))).rejects.toMatchObject({
      status: 404,
      code: ApiErrorCode.NOT_FOUND,
      message: 'We could not find that.',
      issues: [],
    })
  })

  it('reports network failures as kind "network"', async () => {
    const { client } = setup(() => {
      throw new TypeError('Failed to fetch')
    })
    await expect(client.get(endpoints.catalogue.rooms, { retries: 0 })).rejects.toMatchObject({
      kind: 'network',
      code: ApiErrorCode.NETWORK_ERROR,
    })
  })

  it('times out a slow attempt', async () => {
    const { client } = setup(
      (_url, init) =>
        new Promise<Response>((_resolve, reject) => {
          init.signal?.addEventListener('abort', () => reject(new DOMException('Aborted', 'AbortError')))
        }),
    )
    await expect(client.get(endpoints.catalogue.rooms, { timeoutMs: 10, retries: 0 })).rejects.toMatchObject({
      kind: 'timeout',
      code: ApiErrorCode.TIMEOUT,
    })
  })

  it('reports a caller abort as kind "aborted" and does not retry', async () => {
    const controller = new AbortController()
    const { client, fetchMock } = setup(
      (_url, init) =>
        new Promise<Response>((_resolve, reject) => {
          init.signal?.addEventListener('abort', () => reject(new DOMException('Aborted', 'AbortError')))
        }),
    )
    const pending = client.get(endpoints.catalogue.rooms, { signal: controller.signal })
    controller.abort()
    await expect(pending).rejects.toMatchObject({ kind: 'aborted' })
    expect(fetchMock).toHaveBeenCalledTimes(1)
  })

  it('reports a caller abort while the body is downloading as "aborted", not as an unreadable response', async () => {
    const controller = new AbortController()
    const { client, fetchMock } = setup((_url, init) => stalledBody(init))
    const pending = client.get(endpoints.catalogue.rooms, { signal: controller.signal })
    await new Promise((resolve) => setTimeout(resolve, 0)) // headers received, body still streaming
    controller.abort()

    await expect(pending).rejects.toMatchObject({ kind: 'aborted', code: ApiErrorCode.ABORTED })
    expect(fetchMock).toHaveBeenCalledTimes(1)
  })

  it('reports a timeout while the body is downloading as a timeout, and resends the GET', async () => {
    let calls = 0
    const { client, fetchMock } = setup((_url, init) => (++calls === 1 ? stalledBody(init) : json({ items: [], nextCursor: null })))

    await expect(client.get(endpoints.catalogue.rooms, { timeoutMs: 10 })).resolves.toEqual({ items: [], nextCursor: null })
    expect(fetchMock).toHaveBeenCalledTimes(2)
  })

  it('surfaces a body timeout as kind "timeout" when no retry is allowed', async () => {
    const { client } = setup((_url, init) => stalledBody(init))
    await expect(client.get(endpoints.catalogue.rooms, { timeoutMs: 10, retries: 0 })).rejects.toMatchObject({
      kind: 'timeout',
      code: ApiErrorCode.TIMEOUT,
    })
  })

  it('reports a 2xx body that is not valid JSON as "invalid-response" and does not resend it', async () => {
    const { client, fetchMock } = setup(
      () => new Response('{"items":', { status: 200, headers: { 'content-type': 'application/json' } }),
    )
    await expect(client.get(endpoints.catalogue.rooms)).rejects.toMatchObject({
      kind: 'invalid-response',
      code: ApiErrorCode.INVALID_RESPONSE,
    })
    expect(fetchMock).toHaveBeenCalledTimes(1)
  })

  it('does not call a bare 409 (no contract envelope) a version conflict', async () => {
    const { client } = setup(() => new Response(null, { status: 409 }))
    const error = (await client.patch(endpoints.catalogue.room(roomId), { name: 'x', version: 1 }).catch((e: unknown) => e)) as ApiError
    expect(error).toMatchObject({ status: 409, code: ApiErrorCode.CONFLICT })
    expect(error.isConflict).toBe(true)
    expect(error.isVersionConflict).toBe(false)
  })

  it.each([502, 503, 504])('reports %i as unavailable once the GET retries run out', async (status) => {
    const { client, fetchMock } = setup(() => new Response('<html>down</html>', { status, headers: { 'content-type': 'text/html' } }))
    const error = (await client.get(endpoints.catalogue.rooms).catch((e: unknown) => e)) as ApiError
    expect(error).toMatchObject({ status, code: ApiErrorCode.SERVICE_UNAVAILABLE })
    expect(error.isUnavailable).toBe(true)
    expect(fetchMock).toHaveBeenCalledTimes(3)
  })
})

describe('http client — retries', () => {
  it('retries a GET on 503 with jittered backoff', async () => {
    let calls = 0
    const { client, sleep } = setup(() =>
      ++calls < 3 ? json(apiError('SERVICE_UNAVAILABLE', 'Try again shortly.'), 503) : json({ items: [], nextCursor: null }),
    )

    await expect(client.get(endpoints.catalogue.branches)).resolves.toEqual({ items: [], nextCursor: null })
    expect(calls).toBe(3)
    expect(sleep.mock.calls.map(([ms]) => ms)).toEqual([300, 900])
  })

  it('stops after the retry budget', async () => {
    const { client, fetchMock } = setup(() => json(apiError('SERVICE_UNAVAILABLE', 'Down.'), 503))
    await expect(client.get(endpoints.catalogue.rooms)).rejects.toMatchObject({ status: 503, code: ApiErrorCode.SERVICE_UNAVAILABLE })
    expect(fetchMock).toHaveBeenCalledTimes(3)
  })

  it('does not resend ratings: the backend already resends to CP (1 s, 3 s, 9 s) within one call', async () => {
    const { client, fetchMock, sleep } = setup(() => json(apiError('RATINGS_UNAVAILABLE', 'Ratings are unavailable right now.'), 503))

    await expect(client.get(endpoints.ratings, requestPolicies.ratings)).rejects.toMatchObject({
      code: ApiErrorCode.RATINGS_UNAVAILABLE,
      message: 'Ratings are unavailable right now.',
    })
    expect(fetchMock).toHaveBeenCalledTimes(1)
    expect(sleep).not.toHaveBeenCalled()
  })

  it('supports a fixed retry schedule when an endpoint needs one', async () => {
    const { client, fetchMock, sleep } = setup(() => json({}, 503))
    await expect(client.get(endpoints.search, { retries: 3, retryDelaysMs: [1000, 3000, 9000] })).rejects.toMatchObject({ status: 503 })
    expect(fetchMock).toHaveBeenCalledTimes(4)
    expect(sleep.mock.calls.map(([ms]) => ms)).toEqual([1000, 3000, 9000])
  })

  it('is the FE-S03 helper class instance used by services', async () => {
    const { client } = setup(() => json({ ok: true }))
    expect(client).toBeInstanceOf(HttpClient)
    await expect(client.get(endpoints.catalogue.referenceData)).resolves.toEqual({ ok: true })
  })

  it('never resends a create (POST) on a transient failure', async () => {
    const { client, fetchMock } = setup(() => json({}, 502))
    await expect(client.post(endpoints.catalogue.branches, { name: 'Riverside', address: '1 Bach Dang', cityId: 'dn' })).rejects.toMatchObject({
      status: 502,
    })
    expect(fetchMock).toHaveBeenCalledTimes(1)
  })

  it('never resends a version-checked PATCH', async () => {
    const { client, fetchMock } = setup(() => json({}, 503))
    await expect(client.patch(endpoints.catalogue.room(roomId), { name: 'x', version: 2 })).rejects.toMatchObject({ status: 503 })
    expect(fetchMock).toHaveBeenCalledTimes(1)
  })

  it('resends the archive POST, which the contract documents as repeatable', async () => {
    let calls = 0
    const { client } = setup(() => (++calls === 1 ? json({}, 504) : json({ roomId, archivedAt: '2026-12-11T04:30:00Z' })))
    await client.post(endpoints.catalogue.archiveRoom(roomId), undefined, requestPolicies.archiveRoom)
    expect(calls).toBe(2)
  })

  it('fails fast while the login breaker is open (AUTH_UNAVAILABLE)', async () => {
    const { client, fetchMock } = setup(() => json(apiError('AUTH_UNAVAILABLE', 'Sign-in is temporarily unavailable.'), 503))
    await expect(client.get('/api/v1/account/profile', { idempotent: true })).rejects.toMatchObject({ code: ApiErrorCode.AUTH_UNAVAILABLE })
    expect(fetchMock).toHaveBeenCalledTimes(1)
  })

  it('waits for a short Retry-After on 429 and gives up on a long one', async () => {
    let calls = 0
    const short = setup(() => (++calls === 1 ? json({}, 429, { 'retry-after': '2' }) : json({ ok: true })))
    await short.client.get(endpoints.search)
    expect(short.sleep).toHaveBeenCalledWith(2000, undefined)

    const long = setup(() => json({}, 429, { 'retry-after': '60' }))
    await expect(long.client.get(endpoints.search)).rejects.toMatchObject({
      status: 429,
      retryAfterSeconds: 60,
      code: ApiErrorCode.RATE_LIMITED,
    })
    expect(long.fetchMock).toHaveBeenCalledTimes(1)
  })
})

describe('http client — token refresh', () => {
  const isRefresh = (url: string) => url.endsWith(endpoints.auth.refresh)
  const unauthorized = () => json(apiError('UNAUTHORIZED', 'A valid provider access token is required.'), 401)

  it('refreshes once on 401 and resends with the new token', async () => {
    const { client, session, headersOf } = setup((url, init) => {
      if (isRefresh(url)) return json({ accessToken: 'token-2' })
      return new Headers(init.headers).get('Authorization') === 'Bearer token-2' ? json({ ok: true }) : unauthorized()
    })

    await expect(client.get(endpoints.catalogue.rooms)).resolves.toEqual({ ok: true })
    expect(session.getAccessToken()).toBe('token-2')
    expect(session.events).toEqual([{ type: 'tokenRefreshed' }])
    expect(headersOf(1).get('Authorization')).toBeNull() // the refresh call relies on the cookie
  })

  it('shares one refresh between concurrent 401s', async () => {
    let refreshes = 0
    const { client } = setup(async (url, init) => {
      if (isRefresh(url)) {
        refreshes += 1
        await new Promise((r) => setTimeout(r, 5))
        return json({ accessToken: 'token-2' })
      }
      return new Headers(init.headers).get('Authorization') === 'Bearer token-2' ? json({ ok: true }) : unauthorized()
    })

    await Promise.all([
      client.get(endpoints.catalogue.rooms),
      client.get(endpoints.catalogue.branches),
      client.get(endpoints.catalogue.referenceData),
    ])
    expect(refreshes).toBe(1)
  })

  it('ends the session when the refresh is rejected', async () => {
    const { client, session } = setup((url) => (isRefresh(url) ? json(apiError('UNAUTHORIZED', 'Refresh revoked.'), 401) : unauthorized()))

    await expect(client.get(endpoints.catalogue.rooms)).rejects.toMatchObject({ status: 401, code: ApiErrorCode.SESSION_EXPIRED })
    expect(session.events).toEqual([{ type: 'expired' }])
    expect(session.getAccessToken()).toBeNull()
  })

  it('keeps the session when the refresh fails for a transient reason', async () => {
    const { client, session } = setup((url) => {
      if (isRefresh(url)) throw new TypeError('Failed to fetch')
      return unauthorized()
    })
    await expect(client.get(endpoints.catalogue.rooms, { retries: 0 })).rejects.toMatchObject({ kind: 'network' })
    expect(session.events).toEqual([])
    expect(session.getAccessToken()).toBe('token-1')
  })

  it('does not refresh for wrong credentials on the login endpoint', async () => {
    const { client, fetchMock, session } = setup(() => json(apiError('INVALID_CREDENTIALS', 'Wrong email or password.'), 401))
    // auth stays on so only noRefreshPaths stops the refresh (auth: false would skip it on its own).
    await expect(client.post(endpoints.auth.login, {})).rejects.toMatchObject({ code: 'INVALID_CREDENTIALS' })
    expect(fetchMock).toHaveBeenCalledTimes(1)
    expect(session.events).toEqual([])
    expect(session.getAccessToken()).toBe('token-1')
  })

  it('ends the session if a freshly refreshed token is rejected too', async () => {
    const { client, session } = setup((url) => (isRefresh(url) ? json({ accessToken: 'token-2' }) : unauthorized()))
    await expect(client.get(endpoints.catalogue.rooms)).rejects.toMatchObject({ code: ApiErrorCode.SESSION_EXPIRED })
    expect(session.events.at(-1)).toEqual({ type: 'expired' })
  })

  it('refreshes ahead of time when the token is about to expire', async () => {
    const { client, session, headersOf, urlOf } = setup((url) =>
      isRefresh(url) ? json({ accessToken: 'token-2' }) : json({ ok: true }),
    )
    session.setExpiring(true)

    await client.get(endpoints.catalogue.rooms)
    expect(urlOf(0)).toBe(endpoints.auth.refresh)
    expect(headersOf(1).get('Authorization')).toBe('Bearer token-2')
  })

  it('gives a refreshed token the configured lifetime, as the reply has none', async () => {
    const { client, session } = setup(() => json({ accessToken: 'token-2' }))
    const setAccessToken = vi.spyOn(session, 'setAccessToken')
    await client.refreshAccessToken()
    expect(setAccessToken).toHaveBeenCalledWith('token-2', 900)
  })

  it('rejects a refresh response without a token', async () => {
    const { client } = setup(() => json({ nope: true }))
    await expect(client.refreshAccessToken()).rejects.toMatchObject({ kind: 'invalid-response' })
  })
})

describe('http client — review regressions', () => {
  const isRefresh = (url: string) => url.endsWith(endpoints.auth.refresh)
  const unauthorized = () => json(apiError('UNAUTHORIZED', 'A valid provider access token is required.'), 401)

  it('returns a long Retry-After on 503 to the caller instead of sleeping for it', async () => {
    const { client, fetchMock, sleep } = setup(() => json(apiError('SERVICE_UNAVAILABLE', 'Down.'), 503, { 'retry-after': '120' }))

    await expect(client.get(endpoints.catalogue.rooms)).rejects.toMatchObject({ status: 503, retryAfterSeconds: 120 })
    expect(fetchMock).toHaveBeenCalledTimes(1)
    expect(sleep).not.toHaveBeenCalled()
  })

  it('still honours a short Retry-After on 503', async () => {
    let calls = 0
    const { client, sleep } = setup(() => (++calls === 1 ? json({}, 503, { 'retry-after': '3' }) : json({ ok: true })))
    await expect(client.get(endpoints.catalogue.rooms)).resolves.toEqual({ ok: true })
    expect(sleep).toHaveBeenCalledWith(3000, undefined)
  })

  it('keeps the session when the refresh endpoint is rate-limited (429) or times out (408)', async () => {
    for (const status of [429, 408]) {
      const { client, session } = setup((url) => (isRefresh(url) ? json({}, status, { 'retry-after': '1' }) : unauthorized()))

      await expect(client.get(endpoints.catalogue.rooms)).rejects.toMatchObject({ status })
      expect(session.events).toEqual([])
      expect(session.getAccessToken()).toBe('token-1')
    }
  })

  it('ends the session for each refresh status that means a bad cookie (400, 401, 403)', async () => {
    for (const status of [400, 401, 403]) {
      const { client, session } = setup((url) => (isRefresh(url) ? json({}, status) : unauthorized()))
      await expect(client.get(endpoints.catalogue.rooms)).rejects.toMatchObject({ code: ApiErrorCode.SESSION_EXPIRED })
      expect(session.events).toEqual([{ type: 'expired' }])
    }
  })

  it('does not send the request when the early refresh is rejected', async () => {
    const { client, session, fetchMock, urlOf } = setup((url) => (isRefresh(url) ? unauthorized() : json({ ok: true })))
    session.setExpiring(true)

    await expect(client.get(endpoints.catalogue.rooms)).rejects.toMatchObject({ code: ApiErrorCode.SESSION_EXPIRED })
    expect(fetchMock).toHaveBeenCalledTimes(1)
    expect(urlOf(0)).toBe(endpoints.auth.refresh)
    expect(session.events).toEqual([{ type: 'expired' }])
  })

  it('does not start a second refresh when a late 401 arrives after a rejected refresh', async () => {
    let refreshes = 0
    let releaseLate: () => void = () => {}
    const lateGate = new Promise<void>((resolve) => {
      releaseLate = resolve
    })
    const { client, session } = setup(async (url) => {
      if (isRefresh(url)) {
        refreshes += 1
        return unauthorized()
      }
      if (url.endsWith('/branches')) await lateGate // this 401 arrives after the refresh settled
      return unauthorized()
    })

    const early = client.get(endpoints.catalogue.rooms)
    const late = client.get(endpoints.catalogue.branches)
    await expect(early).rejects.toMatchObject({ code: ApiErrorCode.SESSION_EXPIRED })
    releaseLate()
    await expect(late).rejects.toMatchObject({ code: ApiErrorCode.SESSION_EXPIRED })

    expect(refreshes).toBe(1)
    expect(session.events).toEqual([{ type: 'expired' }])
  })

  it('reports expiry once when concurrent 401s share a rejected refresh', async () => {
    let refreshes = 0
    const { client, session } = setup(async (url) => {
      if (isRefresh(url)) {
        refreshes += 1
        await new Promise((r) => setTimeout(r, 5))
        return unauthorized()
      }
      return unauthorized()
    })

    const results = await Promise.allSettled([
      client.get(endpoints.catalogue.rooms),
      client.get(endpoints.catalogue.branches),
      client.get(endpoints.catalogue.referenceData),
    ])
    expect(results.every((r) => r.status === 'rejected')).toBe(true)
    expect(refreshes).toBe(1)
    expect(session.events).toEqual([{ type: 'expired' }])
  })

  it('resends with the new token, without refreshing, when another call refreshed while this one was in flight', async () => {
    const { client, session, fetchMock, headersOf } = setup((_url, init) => {
      if (new Headers(init.headers).get('Authorization') === 'Bearer token-1') {
        session.setAccessToken('token-2', 900) // another request's refresh landed meanwhile
        return unauthorized()
      }
      return json({ ok: true })
    })

    await expect(client.get(endpoints.catalogue.rooms)).resolves.toEqual({ ok: true })
    expect(fetchMock.mock.calls.map(([input]) => String(input)).some(isRefresh)).toBe(false)
    expect(headersOf(1).get('Authorization')).toBe('Bearer token-2')
    expect(session.events).toEqual([])
  })

  it('still refreshes for an anonymous call (no token sent) so a start-up session can be restored', async () => {
    const { client, session } = setup((url, init) => {
      if (isRefresh(url)) return json({ accessToken: 'token-2' })
      return new Headers(init.headers).get('Authorization') === 'Bearer token-2' ? json({ ok: true }) : unauthorized()
    })
    session.notify({ type: 'expired' }) // start with no token
    session.events.length = 0

    await expect(client.get(endpoints.catalogue.rooms)).resolves.toEqual({ ok: true })
    expect(session.events).toEqual([{ type: 'tokenRefreshed' }])
  })
})
