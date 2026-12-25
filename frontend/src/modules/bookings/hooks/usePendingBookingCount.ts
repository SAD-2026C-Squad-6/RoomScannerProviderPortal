import { useEffect } from 'react'

import { useApiQuery } from '@/shared/hooks'

import { bookingService } from '../services'
import { bookingsKeys } from './keys'

/**
 * Requests waiting for an answer, for the nav badge. Refreshed every minute while the tab is
 * visible, and at once after any booking change. Undefined until known or when it can't be read.
 */
export function usePendingBookingCount({ intervalMs = 60_000 }: { intervalMs?: number } = {}): number | undefined {
  const counts = useApiQuery(bookingsKeys.counts(), (signal) => bookingService.countBookings({ signal }), { subject: 'booking' })
  const { refetch } = counts
  useEffect(() => {
    const timer = setInterval(() => {
      if (document.visibilityState === 'visible') refetch()
    }, intervalMs)
    return () => clearInterval(timer)
  }, [intervalMs, refetch])
  return counts.data?.waiting
}
