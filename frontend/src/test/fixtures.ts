import { apiErrorFromResponse } from '@/shared/http/ApiError'
import type { SessionGrant, SessionUser } from '@/state'

/** An ApiError as the HTTP library builds it from a non-2xx response (body: the server's JSON, or null). */
export const httpError = (status: number, body: unknown = null) => apiErrorFromResponse(status, body)

export const TEST_USER: SessionUser = {
  id: '7d1c4b52-2f6a-4c1e-9a3b-5e8f0c2d1a01', email: 'host@roomscanner.test', companyName: 'Sunrise Homestays',
  role: 'PROVIDER', authMethod: 'LOCAL', countryOfResidence: 'VN', pmsEntitled: false,
}

/** What login, refresh and Google finish answer. */
export const signedIn = (accessToken = 'jwe'): SessionGrant => ({ accessToken, expiresIn: 900, user: TEST_USER })
