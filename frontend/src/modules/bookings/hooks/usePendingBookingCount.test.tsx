import { act, renderHook, waitFor } from '@testing-library/react'

import { db } from '@/mocks'
import { authorizeMockApi, setupMockApi } from '@/test/mockApi'

import { usePendingBookingCount } from './usePendingBookingCount'

setupMockApi()
beforeEach(authorizeMockApi)

describe('usePendingBookingCount', () => {
  it('counts the requests waiting for an answer and keeps it fresh', async () => {
    const { result } = renderHook(() => usePendingBookingCount({ intervalMs: 40 }))
    await waitFor(() => expect(result.current).toBe(4))
    act(() => {
      db.bookings.find((booking) => booking.bookingRef === 'BK-10482')!.status = 'CONFIRMED'
    })
    await waitFor(() => expect(result.current).toBe(3))
  })
})
