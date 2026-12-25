/**
 * Test helpers for code that talks to the API: the mock backend runs in-process (MSW), so tests
 * exercise the real HTTP client, services and hooks.
 */
import { http, HttpResponse } from 'msw'

import { issueToken, mockSessionStorageKey, resetMockDb } from '@/mocks'
import { mockServer } from '@/mocks/node'
import { sessionBridge } from '@/state'

export { http, HttpResponse, mockServer }

/** Call once per test file. */
export function setupMockApi() {
  beforeAll(() => mockServer.listen({ onUnhandledFrame: 'error' }))
  afterEach(() => {
    mockServer.resetHandlers()
    resetMockDb()
    sessionStorage.clear()
    localStorage.clear()
    sessionBridge.clearAccessToken()
  })
  afterAll(() => mockServer.close())
}

/** Starts the next app render signed in (the mock refresh cookie). */
export function signInForNextRender(email = 'owner@sunrisehomestay.vn') {
  sessionStorage.setItem(
    mockSessionStorageKey,
    JSON.stringify({ id: 'p1', email, companyName: 'Sunrise Homestay', role: 'PROVIDER', authMethod: 'LOCAL', countryOfResidence: 'VN', pmsEntitled: false }),
  )
}

/** For component tests without the app shell: API calls carry a valid mock access token. */
export function authorizeMockApi() {
  sessionBridge.setAccessToken(issueToken(3600), 3600)
}
