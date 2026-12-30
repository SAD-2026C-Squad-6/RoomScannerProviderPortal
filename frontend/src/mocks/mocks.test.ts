import { endpoints } from '@/config/endpoints'
import type { AccessTokenResponse, ListingRoom, ListingRoomImages, Page, ProfileDto, RatingStatistics, RoomDetail, SearchPage, SsoSignInResponse } from '@/shared/contract'
import { ApiError } from '@/shared/http/ApiError'
import { HttpClient, type SessionPort } from '@/shared/http/HttpClient'

import { db, mockTiming, resetMockDb } from '.'
import { mockServer } from './node'

function client() {
  let token: string | null = null
  const session: SessionPort = {
    getAccessToken: () => token,
    isAccessTokenExpiring: () => false,
    setAccessToken: (value) => {
      token = value
    },
    notify: () => {},
  }
  const http = new HttpClient({
    origin: location.origin,
    session,
    refreshPath: endpoints.auth.refresh,
    accessTokenSeconds: 900,
    noRefreshPaths: [endpoints.auth.login, endpoints.auth.refresh, endpoints.auth.register],
    credentialedPathPrefix: '/api/v1/auth/',
    retries: 0,
    fetch: (...args) => globalThis.fetch(...args),
  })
  return { http, setToken: (value: string | null) => (token = value) }
}

async function failure(promise: Promise<unknown>): Promise<ApiError> {
  try {
    await promise
  } catch (error) {
    return error as ApiError
  }
  throw new Error('expected the request to fail')
}

async function signedIn() {
  const api = client()
  const data = await api.http.post<AccessTokenResponse>(endpoints.auth.login, { email: 'owner@sunrise.vn', password: 'any' })
  api.setToken(data.accessToken)
  return api
}

beforeAll(() => mockServer.listen({ onUnhandledFrame: 'error' }))
beforeEach(() => {
  mockTiming.settleMs = 5
})
afterEach(() => {
  mockServer.resetHandlers()
  resetMockDb()
  sessionStorage.clear()
  localStorage.clear()
})

const settle = () => new Promise((resolve) => setTimeout(resolve, mockTiming.settleMs + 30))
afterAll(() => mockServer.close())

describe('mock auth', () => {
  it('signs in with any details and restores the session on refresh', async () => {
    const api = await signedIn()
    expect((await api.http.get<ProfileDto>(endpoints.account.me)).email).toBe('owner@sunrise.vn')
    resetMockDb() // as a page reload does
    const data = await api.http.post<AccessTokenResponse>(endpoints.auth.refresh)
    expect(data).toEqual({ accessToken: expect.any(String) })
    api.setToken(data.accessToken)
    expect((await api.http.get<ProfileDto>(endpoints.account.me)).email).toBe('owner@sunrise.vn')
    await api.http.post(endpoints.auth.logout)
    expect((await failure(api.http.post(endpoints.auth.refresh))).status).toBe(401)
  })

  it('locks sign-in after five wrong passwords in a minute (PP-LOGIN-M02)', async () => {
    const { http } = client()
    const attempt = () => http.post(endpoints.auth.login, { email: 'a@b.vn', password: 'wrong' })
    for (let index = 0; index < 4; index += 1) expect((await failure(attempt())).status).toBe(401)
    const locked = await failure(attempt())
    expect(locked.status).toBe(429)
    expect(locked.retryAfterSeconds).toBeUndefined()
  })

  it.each([
    ['unavailable@b.vn', 503, undefined],
    ['inactive@b.vn', 403, undefined],
    ['busy@b.vn', 429, 5],
  ])('%s → %i, wait %s', async (email, status, retryAfterSeconds) => {
    const error = await failure(client().http.post(endpoints.auth.login, { email, password: 'x' }))
    expect([error.status, error.retryAfterSeconds]).toEqual([status, retryAfterSeconds])
  })

  it('registers, refuses a taken email and needs activation first', async () => {
    const { http } = client()
    const form = { email: 'new@host.vn', phoneDialCode: '+84', phoneNumber: '912345678', country: 'VN', companyName: 'New', address: '1 Road', password: 'Valid#Pass1', repeatPassword: 'Valid#Pass1' }
    expect((await http.request('POST', endpoints.auth.register, { body: form })).status).toBe(201)
    expect((await failure(http.post(endpoints.auth.login, { email: 'new@host.vn', password: 'x' }))).status).toBe(403)
    const taken = await failure(http.post(endpoints.auth.register, { ...form, email: 'taken@host.vn' }))
    expect(taken.fieldErrors.email).toMatch(/already been registered/)
    await http.post(endpoints.auth.activate, { token: 'abc' })
    expect((await http.post<AccessTokenResponse>(endpoints.auth.login, { email: 'new@host.vn', password: 'x' })).accessToken).toBeTruthy()
  })

  it('asks a new Google user to complete the profile, without signing in', async () => {
    const { http } = client()
    const data = await http.post<SsoSignInResponse>(endpoints.auth.googleSignIn, { token: 'mock-new' })
    expect(data.status).toBe('REGISTRATION_REQUIRED')
    if (data.status !== 'REGISTRATION_REQUIRED') return
    await http.post(endpoints.auth.googleRegister, {
      registrationToken: data.registrationToken,
      phoneDialCode: '+84',
      phoneNumber: '912345678',
      country: 'VN',
      companyName: 'Hill Stay',
      address: '2 Road',
    })
    expect((await failure(http.post(endpoints.auth.refresh))).status).toBe(401)
  })
})

describe('mock catalogue', () => {
  it('refuses calls without a token', async () => {
    expect((await failure(client().http.get(endpoints.catalogue.branches))).status).toBe(401)
  })

  it('pages rooms by branch with a cursor', async () => {
    const { http } = await signedIn()
    const first = await http.get<Page<ListingRoom>>(endpoints.catalogue.rooms, { query: { branchId: 'b-dalat', limit: 2 } })
    expect(first.items).toHaveLength(2)
    expect(first.nextCursor).not.toBeNull()
    const second = await http.get<Page<ListingRoom>>(endpoints.catalogue.rooms, { query: { branchId: 'b-dalat', limit: 2, cursor: first.nextCursor! } })
    expect(second.items[0]?.roomId).not.toBe(first.items[0]?.roomId)
    expect(second.items.every((room) => room.branchId === 'b-dalat')).toBe(true)
  })

  it('creates a room as a draft that goes on sale', async () => {
    const { http } = await signedIn()
    const { data, status } = await http.request<ListingRoom>('POST', endpoints.catalogue.branchRooms('b-dalat'), { body: {
      name: 'Garden Twin',
      roomType: 'SINGLE_TWIN',
      capacity: 2,
      amenities: ['FREE_WIFI'],
      sellable: { nightlyRate: { amount: 4000, currency: 'USD' }, baseQuantity: 2 },
    } })
    expect([status, data.status]).toEqual([201, 'DRAFT'])
    await settle()
    const detail = await http.get<RoomDetail>(endpoints.catalogue.room(data.roomId))
    expect(detail.status).toBe('ACTIVE')
    expect(detail.sellable?.pricePerNight.amount).toBe(4000)
  })

  it('validates a new room field by field', async () => {
    const { http } = await signedIn()
    const error = await failure(http.post(endpoints.catalogue.branchRooms('b-dalat'), { name: '', roomType: 'DOUBLE', capacity: 0, sellable: { nightlyRate: { amount: 100, currency: 'USD' }, baseQuantity: 1 } }))
    expect(error.status).toBe(400)
    expect(Object.keys(error.fieldErrors)).toEqual(['name', 'capacity'])
  })

  it('rejects a stale version', async () => {
    const { http } = await signedIn()
    const data = await http.patch<ListingRoom>(endpoints.catalogue.room('r-lake'), { version: 1, name: 'Lake View Deluxe' })
    expect(data.version).toBe(2)
    const stale = await failure(http.patch(endpoints.catalogue.room('r-lake'), { version: 1, capacity: 3 }))
    expect(stale.isVersionConflict).toBe(true)
  })

  it('archives through a pending state', async () => {
    mockTiming.settleMs = 150
    const { http } = await signedIn()
    const pending = await http.request<ListingRoom>('POST', endpoints.catalogue.archiveRoom('r-attic'))
    expect([pending.status, pending.data.status]).toEqual([202, 'ARCHIVE_PENDING'])
    expect((await failure(http.patch(endpoints.catalogue.room('r-attic'), { version: 2, name: 'x' }))).status).toBe(422)
    await settle()
    expect((await http.request('POST', endpoints.catalogue.archiveRoom('r-attic'))).status).toBe(200)
    expect((await failure(http.get(endpoints.catalogue.room('r-attic')))).status).toBe(404)
    expect((await http.get<{ roomId: string }>(endpoints.catalogue.archivedRoom('r-attic'))).roomId).toBe('r-attic')
  })

  it('uploads, refuses and reorders photos', async () => {
    const { http } = await signedIn()
    const upload = (file: File) => {
      const form = new FormData()
      form.append('file', file)
      return http.post<ListingRoomImages>(endpoints.catalogue.roomImages('r-attic'), form)
    }
    const added = await upload(new File(['x'], 'bed.png', { type: 'image/png' }))
    expect(added.images).toHaveLength(1)
    expect((await failure(upload(new File(['x'], 'pool.webp', { type: 'image/webp' })))).status).toBe(415)
    const lake = db.rooms.find((room) => room.roomId === 'r-lake')!
    lake.images.push(...lake.images.slice(0, 3).map((image, index) => ({ ...image, imageId: `extra-${index}` })))
    const full = new FormData()
    full.append('file', new File(['x'], 'a.jpg', { type: 'image/jpeg' }))
    expect((await failure(http.post(endpoints.catalogue.roomImages('r-lake'), full))).code).toBe('IMAGE_LIMIT_REACHED')
    const ids = lake.images.map((image) => image.imageId).reverse()
    const reordered = await http.put<ListingRoomImages>(endpoints.catalogue.roomImageOrder('r-lake'), { imageIds: ids, version: lake.version })
    expect(reordered.images.map((image) => image.imageId)).toEqual(ids)
  })

  it('can simulate an outage', async () => {
    const { http } = await signedIn()
    localStorage.setItem('rs-mock-fail', 'catalogue')
    const error = await failure(http.get(endpoints.catalogue.branches))
    expect([error.status, error.code]).toEqual([503, 'SERVICE_UNAVAILABLE'])
  })
})

describe('mock search and ratings', () => {
  it('searches the host’s own rooms by term ignoring accents, with OR amenities', async () => {
    const { http } = await signedIn()
    const data = await http.get<SearchPage>(endpoints.search, { query: { term: 'búnk', amenities: ['PETS_ALLOWED'] } })
    expect(data.providers.map((provider) => provider.name)).toEqual(['Sunrise Homestay'])
    expect(data.providers[0]!.roomSummaries.map((room) => room.roomId)).toEqual(['r-bungalow', 'r-dorm'])
  })

  it('refuses check-out before check-in', async () => {
    const { http } = await signedIn()
    expect((await failure(http.get(endpoints.search, { query: { checkIn: '2027-01-10', checkOut: '2027-01-09' } }))).status).toBe(400)
  })

  it('returns asked scopes and pages comments', async () => {
    const { http } = await signedIn()
    const data = await http.get<RatingStatistics>(endpoints.ratings, { query: { scope: 'OVERALL,ROOM' } })
    expect(data.overall?.average).toBe(4.6)
    expect(data.subcategories?.service).toBeNull()
    expect(data.subcategories?.room?.average).toBe(4.3)
    expect(data.comments).toHaveLength(20)
    const next = await http.get<RatingStatistics>(endpoints.ratings, { query: { commentsCursor: data.commentsCursor! } })
    expect(next.comments?.[0]?.reviewId).toBe('rv-21')
  })

  it('reports ratings unavailable', async () => {
    const { http } = await signedIn()
    localStorage.setItem('rs-mock-fail', 'ratings')
    expect((await failure(http.get(endpoints.ratings))).code).toBe('RATINGS_UNAVAILABLE')
  })
})
