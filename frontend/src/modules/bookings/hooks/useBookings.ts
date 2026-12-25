import { useApiQuery, useCursorList } from '@/shared/hooks'

import { bookingService } from '../services'
import type { BookingFilters, StayWindow } from '../types'
import { bookingsKeys } from './keys'

/** One workflow list, paged by cursor (PP-ROOM-M02). Booking decides the order. */
export function useBookings(filters: BookingFilters) {
  return useCursorList(bookingsKeys.list(filters), (cursor, signal) => bookingService.listBookings(filters, { cursor, signal }), { subject: 'booking' })
}

/** How many bookings each list holds, for the tab counts. */
export function useBookingCounts(branchId?: string) {
  return useApiQuery(bookingsKeys.counts(branchId), (signal) => bookingService.countBookings({ branchId, signal }), { subject: 'booking', keepPreviousData: true })
}

/** One booking in full, with its price and payment. */
export function useBookingDetails(ref: string | undefined) {
  return useApiQuery(bookingsKeys.detail(ref ?? ''), (signal) => bookingService.getBooking(ref!, signal), { enabled: Boolean(ref), subject: 'booking' })
}

/** A room's bookings, latest stay first, for its page. */
export function useRoomBookings(roomId: string) {
  return useCursorList(bookingsKeys.room(roomId), (cursor, signal) => bookingService.listRoomBookings(roomId, { cursor, signal }), { subject: 'booking' })
}

/** Waiting and confirmed stays in a window, for the Today ledger. */
export function useStays(window: StayWindow, branchId?: string) {
  return useApiQuery(bookingsKeys.window(window, branchId), (signal) => bookingService.listStays(window, { branchId, signal }), { subject: 'booking', keepPreviousData: true })
}
