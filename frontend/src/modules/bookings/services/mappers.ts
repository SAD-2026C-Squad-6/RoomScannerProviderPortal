/** Booking DTOs → the bookings module's models. The only code that reads Booking wire names. */
import type { BookingActorDto, BookingDetailDto, BookingStatusDto, BookingSummaryDto, PaymentStatusDto } from '@/shared/contract'

import type { Booking, BookingActor, BookingDetails, BookingStatus, BookingView, PaymentState } from '../types'

const statuses: Record<BookingStatusDto, BookingStatus> = {
  PENDING_APPROVAL: 'waiting',
  CONFIRMED: 'confirmed',
  COMPLETED: 'completed',
  CANCELLED: 'cancelled',
}

const actors: Record<BookingActorDto, BookingActor> = { CUSTOMER: 'guest', PROVIDER: 'host', SYSTEM: 'system' }

const payments: Record<PaymentStatusDto, PaymentState> = {
  HELD: 'held',
  RELEASED: 'released',
  REFUND_PENDING: 'refund-pending',
  REFUNDED: 'refunded',
  REFUND_FAILED: 'refund-failed',
}

/** The list query for each workflow view. */
export const viewQuery: Record<BookingView, { status?: BookingStatusDto; archived: boolean }> = {
  waiting: { status: 'PENDING_APPROVAL', archived: false },
  upcoming: { status: 'CONFIRMED', archived: false },
  past: { status: 'COMPLETED', archived: false },
  cancelled: { status: 'CANCELLED', archived: false },
  archived: { archived: true },
}

export function toBooking(dto: BookingSummaryDto): Booking {
  return {
    ref: dto.bookingRef,
    status: statuses[dto.status],
    guestName: dto.guestName,
    roomId: dto.roomId,
    roomName: dto.roomName,
    branchId: dto.branchId,
    branchName: dto.branchName,
    checkIn: dto.checkIn,
    checkOut: dto.checkOut,
    nights: dto.nights,
    adults: dto.adults,
    children: dto.children,
    rooms: dto.roomQuantity,
    total: dto.total,
    receivedAt: dto.receivedAt,
    archived: dto.archivedAt !== null,
    cancelledBy: dto.cancelledBy ? actors[dto.cancelledBy] : null,
  }
}

export function toBookingDetails(dto: BookingDetailDto): BookingDetails {
  return {
    ...toBooking(dto),
    nightlyRate: dto.nightlyRate,
    subtotal: dto.subtotal,
    discount: dto.discount ? { name: dto.discount.packageName, amount: dto.discount.amount } : null,
    premiumGuest: dto.membershipTier === 'PREMIUM',
    cancelReason: dto.cancelReason,
    payment: { state: payments[dto.payment.status], reference: dto.payment.reference, failureReason: dto.payment.failureReason },
    decidedAt: dto.decidedAt,
  }
}

/** Whether a body looks like a booking, e.g. the `current` a 409 carries. */
export function isBookingDetailDto(value: unknown): value is BookingDetailDto {
  return typeof value === 'object' && value !== null && 'bookingRef' in value && 'payment' in value
}
