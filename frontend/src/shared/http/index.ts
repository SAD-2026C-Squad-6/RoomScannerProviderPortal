/**
 * HTTP library: the only code that talks to the network. Services import `http` from here;
 * hooks and UI never do (enforced by lint). Paths and per-endpoint policies come from
 * '@/config/endpoints'.
 *
 *   http.get<CursorPage<ListingRoom>>(endpoints.catalogue.rooms, { query: { branchId, cursor }, signal })
 *   http.patch<ListingRoom>(endpoints.catalogue.room(roomId), { capacity: 3, version: room.version })
 *   http.get<RatingStatistics>(endpoints.ratings, { query: { scope: 'OVERALL,SERVICE' }, ...requestPolicies.ratings })
 */
import { authPathsWithoutRefresh, credentialedPathPrefix, endpoints } from '@/config/endpoints'
import { env } from '@/config/env'
import { accountSettings } from '@/config/limits'
import { sessionBridge } from '@/state'

import { HttpClient } from './HttpClient'

export const http = new HttpClient({
  origin: env.gatewayUrl,
  session: sessionBridge,
  refreshPath: endpoints.auth.refresh,
  accessTokenSeconds: accountSettings.accessTokenSeconds,
  noRefreshPaths: authPathsWithoutRefresh,
  credentialedPathPrefix,
})

export { HttpClient } from './HttpClient'
export type { HttpClientConfig, SessionPort } from './HttpClient'
export { ApiError, ApiErrorCode, isApiError } from './ApiError'
export type { ApiErrorIssue, ApiErrorKind } from './ApiError'
export { buildUrl } from './url'
export type {
  CursorPage,
  CursorQuery,
  HttpMethod,
  HttpResponse,
  QueryParams,
  RefreshResponse,
  RequestOptions,
} from './types'
