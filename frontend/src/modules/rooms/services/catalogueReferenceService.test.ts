import { endpoints } from '@/config/endpoints'
import { http } from '@/shared/http'
import { apiError } from '@/test/fixtures/rooms'

import { getRoomReferenceData, listBranches } from './catalogueReferenceService'

vi.mock('@/shared/http', async (importActual) => ({
  ...(await importActual<typeof import('@/shared/http')>()),
  http: { get: vi.fn(), post: vi.fn(), put: vi.fn(), patch: vi.fn(), delete: vi.fn(), request: vi.fn() },
}))

const get = vi.mocked(http.get)
const branch = (id: string) => ({ branchId: id, name: `Branch ${id}`, address: '1 Le Loi', cityId: 'VN-HCM', cityName: 'Ho Chi Minh City', countryCode: 'VN', version: 1 })

beforeEach(() => vi.clearAllMocks())

describe('listBranches', () => {
  it('follows the cursor until the last page', async () => {
    get.mockResolvedValueOnce({ items: [branch('1')], nextCursor: 'next' }).mockResolvedValueOnce({ items: [branch('2')], nextCursor: null })

    const branches = await listBranches()

    expect(get).toHaveBeenNthCalledWith(1, endpoints.catalogue.branches, { query: { cursor: null, limit: 50 }, signal: undefined })
    expect(get).toHaveBeenNthCalledWith(2, endpoints.catalogue.branches, { query: { cursor: 'next', limit: 50 }, signal: undefined })
    expect(branches).toEqual([
      { id: '1', name: 'Branch 1', cityName: 'Ho Chi Minh City', countryCode: 'VN' },
      { id: '2', name: 'Branch 2', cityName: 'Ho Chi Minh City', countryCode: 'VN' },
    ])
  })

  it('stops after a bounded number of pages if the cursor never ends', async () => {
    get.mockResolvedValue({ items: [], nextCursor: 'again' })
    await listBranches()
    expect(get).toHaveBeenCalledTimes(20)
  })

  it('rejects when a page fails', async () => {
    get.mockRejectedValue(apiError('NETWORK_ERROR', 0))
    await expect(listBranches()).rejects.toMatchObject({ code: 'NETWORK_ERROR' })
  })
})

describe('getRoomReferenceData', () => {
  it('accepts amenities as contract codes or { code, label } objects', async () => {
    get.mockResolvedValue({ roomTypes: ['DOUBLE'], amenities: ['FREE_WIFI', { code: 'KITCHEN', label: 'Shared kitchen' }, { code: 'NEW_THING' }] })

    const data = await getRoomReferenceData()

    expect(get).toHaveBeenCalledWith(endpoints.catalogue.referenceData, { signal: undefined })
    expect(data).toEqual({
      roomTypes: ['DOUBLE'],
      amenities: [
        { code: 'FREE_WIFI', label: 'Free Wi-Fi' },
        { code: 'KITCHEN', label: 'Shared kitchen' },
        { code: 'NEW_THING', label: 'New thing' },
      ],
    })
  })

  it('returns empty lists when the server omits them', async () => {
    get.mockResolvedValue({})
    expect(await getRoomReferenceData()).toEqual({ amenities: [], roomTypes: [] })
  })

  it('rejects on a server error', async () => {
    get.mockRejectedValue(apiError('SERVICE_UNAVAILABLE', 503))
    await expect(getRoomReferenceData()).rejects.toMatchObject({ status: 503 })
  })
})
