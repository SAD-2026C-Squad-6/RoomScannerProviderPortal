/**
 * Bookings as the screens use them. No wire names here: the service maps Booking's DTOs to these,
 * so a different Booking contract changes the mappers, not the hooks or components.
 */
import type { MoneyValue } from '@/utils/money'

export type Money = MoneyValue

/** waiting: the guest is waiting for the host's answer (PENDING_APPROVAL). */
export type BookingStatus = 'waiting' | 'confirmed' | 'completed' | 'cancelled'

/** The workflow lists (PP-ROOM-M02). Archived holds finished bookings the host put away. */
export type BookingView = 'waiting' | 'upcoming' | 'past' | 'cancelled' | 'archived'

export type BookingActor = 'guest' | 'host' | 'system'

export interface Booking {
  ref: string
  status: BookingStatus
  guestName: string
  roomId: string
  roomName: string
  branchId: string
  branchName: string
  /** YYYY-MM-DD. */
  checkIn: string
  /** YYYY-MM-DD, the morning the guest leaves. */
  checkOut: string
  nights: number
  adults: number
  children: number
  /** Units of the room booked. */
  rooms: number
  total: Money
  receivedAt: string
  archived: boolean
  cancelledBy: BookingActor | null
}

export type PaymentState = 'held' | 'released' | 'refund-pending' | 'refunded' | 'refund-failed'

export interface BookingDetails extends Booking {
  nightlyRate: Money
  subtotal: Money
  /** Premium discount applied when the guest booked (PP-DISCOUNT-S01). */
  discount: { name: string; amount: Money } | null
  premiumGuest: boolean
  cancelReason: string | null
  payment: { state: PaymentState; reference: string | null; failureReason: string | null }
  decidedAt: string | null
}

export interface BookingPage {
  items: Booking[]
  nextCursor: string | null
}

export type BookingCounts = Record<BookingView, number>

export interface BookingFilters {
  view: BookingView
  branchId?: string
  /** Guest name or booking number. */
  term?: string
}

/** Stays that overlap these dates (check-in before `to`, check-out after `from`). */
export interface StayWindow {
  from: string
  to: string
}
