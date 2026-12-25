import type { BookingFilters, StayWindow } from '../types'

/** Query keys for bookings; any booking change refreshes everything under `all`. */
export const bookingsKeys = {
  all: ['bookings'] as const,
  list: (filters: BookingFilters) => ['bookings', 'list', filters] as const,
  window: (window: StayWindow, branchId?: string) => ['bookings', 'window', window, branchId ?? 'all'] as const,
  counts: (branchId?: string) => ['bookings', 'counts', branchId ?? 'all'] as const,
  detail: (ref: string) => ['bookings', 'detail', ref] as const,
  room: (roomId: string) => ['bookings', 'room', roomId] as const,
}
