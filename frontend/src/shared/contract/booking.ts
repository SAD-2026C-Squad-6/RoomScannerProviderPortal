/**
 * Booking and Payment DTOs. PROPOSED (frontend/context.md §10.2), not a published contract:
 * the bookings service maps these to its own models, so a different shape later means changing
 * this file, the mappers and the mocks only.
 */
import type { IsoDate, Money, ResourceId, RoomType, UtcTimestamp } from './catalogue'

export type BookingStatusDto = 'PENDING_APPROVAL' | 'CONFIRMED' | 'CANCELLED' | 'COMPLETED'
export type BookingActorDto = 'CUSTOMER' | 'PROVIDER' | 'SYSTEM'
export type PaymentStatusDto = 'HELD' | 'RELEASED' | 'REFUND_PENDING' | 'REFUNDED' | 'REFUND_FAILED'

export interface BookingSummaryDto {
  bookingRef: string
  status: BookingStatusDto
  /** Name the customer booked under (Customer Portal sends it with the request). */
  guestName: string
  roomId: ResourceId
  roomName: string
  roomType: RoomType
  branchId: ResourceId
  branchName: string
  checkIn: IsoDate
  /** Exclusive: the morning the guest leaves. */
  checkOut: IsoDate
  nights: number
  adults: number
  children: number
  /** Units of the room booked. */
  roomQuantity: number
  total: Money
  receivedAt: UtcTimestamp
  /** Set when the host archived it from the workflow lists; status is unchanged. */
  archivedAt: UtcTimestamp | null
  cancelledBy: BookingActorDto | null
}

export interface BookingDetailDto extends BookingSummaryDto {
  nightlyRate: Money
  subtotal: Money
  /** The Premium discount package applied when the guest booked, if any. */
  discount: { packageId: ResourceId; packageName: string; amount: Money } | null
  membershipTier: 'PREMIUM' | 'STANDARD'
  cancelReason: string | null
  /** The guest's payment held by Provider Portal (escrow): released on approval, refunded on cancel. */
  payment: { status: PaymentStatusDto; reference: string | null; failureReason: string | null }
  decidedAt: UtcTimestamp | null
}

export interface BookingPageDto {
  items: BookingSummaryDto[]
  nextCursor: string | null
}

export interface BookingCountsDto {
  pendingApproval: number
  confirmed: number
  completed: number
  cancelled: number
  archived: number
}

export interface CancelBookingRequest {
  reason?: string
}
