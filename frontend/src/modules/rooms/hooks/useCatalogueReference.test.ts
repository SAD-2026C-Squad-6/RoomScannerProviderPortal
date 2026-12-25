import { act, renderHook, waitFor } from '@testing-library/react'

import { apiError } from '@/test/fixtures/rooms'

import { getRoomReferenceData, listBranches } from '../services'
import { useAmenityOptions, useBranches } from './useCatalogueReference'

vi.mock('../services', async (importActual) => ({
  ...(await importActual<typeof import('../services')>()),
  listBranches: vi.fn(),
  getRoomReferenceData: vi.fn(),
}))

beforeEach(() => vi.clearAllMocks())

describe('useBranches', () => {
  it('returns the branches', async () => {
    vi.mocked(listBranches).mockResolvedValue([{ id: '1', name: 'Saigon Central', cityName: 'Ho Chi Minh City', countryCode: 'VN' }])
    const { result } = renderHook(() => useBranches())
    expect(result.current.branches).toEqual([])
    await waitFor(() => expect(result.current.branches).toHaveLength(1))
  })

  it('reports a failure and retries', async () => {
    vi.mocked(listBranches).mockRejectedValueOnce(apiError('TIMEOUT', 0)).mockResolvedValueOnce([])
    const { result } = renderHook(() => useBranches())
    await waitFor(() => expect(result.current.error).toBe('The service didn’t answer. Try again in a minute.'))
    act(() => result.current.reload())
    await waitFor(() => expect(result.current.status).toBe('success'))
    expect(result.current.branches).toEqual([])
  })
})

describe('useAmenityOptions', () => {
  it('returns the amenity options from reference data', async () => {
    vi.mocked(getRoomReferenceData).mockResolvedValue({ roomTypes: [], amenities: [{ code: 'KITCHEN', label: 'Kitchen' }] })
    const { result } = renderHook(() => useAmenityOptions())
    await waitFor(() => expect(result.current.options).toEqual([{ code: 'KITCHEN', label: 'Kitchen' }]))
  })

  it('reports a failure with a readable message', async () => {
    vi.mocked(getRoomReferenceData).mockRejectedValue(new Error('unexpected'))
    const { result } = renderHook(() => useAmenityOptions())
    await waitFor(() => expect(result.current.error).toBe('The amenity list can’t load right now. Try again.'))
    expect(result.current.options).toEqual([])
  })
})
