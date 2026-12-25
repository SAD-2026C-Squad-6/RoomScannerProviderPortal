/**
 * Seed bookings for the mock Booking service, with dates relative to today so the Waiting,
 * Upcoming and Past lists always make sense. Names follow the design's "Bookings" screen.
 */
import type { BookingActorDto, BookingDetailDto, BookingStatusDto, PaymentStatusDto } from '@/shared/contract'
import { addDays, todayIso } from '@/utils/dates'

import { branches, rooms } from './seed'

interface BookingSeed {
  ref: string
  guest: string
  roomId: string
  /** Check-in, in days from today. */
  from: number
  nights: number
  adults: number
  children?: number
  quantity?: number
  /** Days before today the request came in. */
  received: number
  status: BookingStatusDto
  cancelledBy?: BookingActorDto
  cancelReason?: string
  archived?: boolean
  /** Winter Saver percentage for Premium guests. */
  discountPercent?: number
}

const seeds: BookingSeed[] = [
  { ref: 'BK-10482', guest: 'Linh Tran', roomId: 'r-deluxe', from: 10, nights: 3, adults: 2, children: 1, received: 1, status: 'PENDING_APPROVAL', discountPercent: 10 },
  { ref: 'BK-10479', guest: 'Marco Rossi', roomId: 'r-family', from: 14, nights: 3, adults: 4, children: 2, quantity: 2, received: 3, status: 'PENDING_APPROVAL' },
  { ref: 'BK-10475', guest: 'Aiko Sato', roomId: 'r-twin', from: 1, nights: 2, adults: 2, received: 5, status: 'PENDING_APPROVAL' },
  { ref: 'BK-10471', guest: 'David Kim', roomId: 'r-deluxe', from: 0, nights: 2, adults: 2, received: 6, status: 'PENDING_APPROVAL' },
  { ref: 'BK-10468', guest: 'Sarah Lee', roomId: 'r-deluxe', from: 0, nights: 2, adults: 2, received: 12, status: 'CONFIRMED' },
  { ref: 'BK-10466', guest: 'Emma Wilson', roomId: 'r-lake', from: 2, nights: 5, adults: 2, received: 21, status: 'CONFIRMED' },
  { ref: 'BK-10463', guest: 'Quang Vu', roomId: 'r-family', from: -1, nights: 2, adults: 3, children: 1, received: 15, status: 'CONFIRMED' },
  { ref: 'BK-10462', guest: 'Sara Lopez', roomId: 'r-bungalow', from: 4, nights: 2, adults: 2, received: 8, status: 'CANCELLED', cancelledBy: 'PROVIDER', cancelReason: 'The bungalow is closed for repairs on these dates.' },
  { ref: 'BK-10451', guest: 'Tom Becker', roomId: 'r-bungalow', from: -5, nights: 1, adults: 2, received: 30, status: 'CANCELLED', cancelledBy: 'CUSTOMER' },
  { ref: 'BK-10458', guest: 'Nguyen Minh', roomId: 'r-twin', from: -22, nights: 2, adults: 1, received: 38, status: 'COMPLETED' },
  { ref: 'BK-10436', guest: 'Hoa Pham', roomId: 'r-family', from: -43, nights: 2, adults: 3, children: 1, received: 64, status: 'COMPLETED' },
  { ref: 'BK-10402', guest: 'Ana Garcia', roomId: 'r-bungalow', from: -60, nights: 3, adults: 2, received: 90, status: 'COMPLETED', archived: true },
  { ref: 'BK-10399', guest: 'Peter Novak', roomId: 'r-lake', from: -52, nights: 2, adults: 1, received: 70, status: 'CANCELLED', cancelledBy: 'CUSTOMER', archived: true },
]

const paymentFor = (status: BookingStatusDto): PaymentStatusDto =>
  status === 'PENDING_APPROVAL' ? 'HELD' : status === 'CANCELLED' ? 'REFUNDED' : 'RELEASED'

/** A timestamp `daysAgo` days before now, at 09:00 UTC. */
const daysAgo = (days: number) => `${addDays(todayIso(), -days)}T09:00:00Z`

export function seedBookings(): BookingDetailDto[] {
  const today = todayIso()
  return seeds.map((seed) => {
    const room = rooms.find((entry) => entry.roomId === seed.roomId)!
    const branch = branches.find((entry) => entry.branchId === room.branchId)!
    const rate = room.sellable!.pricePerNight
    const quantity = seed.quantity ?? 1
    const subtotal = rate.amount * seed.nights * quantity
    const discount = seed.discountPercent ? Math.round((subtotal * seed.discountPercent) / 100) : 0
    const decided = seed.status !== 'PENDING_APPROVAL' && seed.cancelledBy !== 'CUSTOMER'
    return {
      bookingRef: seed.ref,
      status: seed.status,
      guestName: seed.guest,
      roomId: room.roomId,
      roomName: room.name,
      roomType: room.roomType,
      branchId: branch.branchId,
      branchName: branch.name,
      checkIn: addDays(today, seed.from),
      checkOut: addDays(today, seed.from + seed.nights),
      nights: seed.nights,
      adults: seed.adults,
      children: seed.children ?? 0,
      roomQuantity: quantity,
      total: { amount: subtotal - discount, currency: rate.currency },
      receivedAt: daysAgo(seed.received),
      archivedAt: seed.archived ? daysAgo(1) : null,
      cancelledBy: seed.cancelledBy ?? null,
      nightlyRate: rate,
      subtotal: { amount: subtotal, currency: rate.currency },
      discount: discount ? { packageId: 'p-winter', packageName: `Winter Saver −${seed.discountPercent}%`, amount: { amount: discount, currency: rate.currency } } : null,
      membershipTier: discount ? 'PREMIUM' : 'STANDARD',
      cancelReason: seed.cancelReason ?? null,
      payment: { status: paymentFor(seed.status), reference: `pi_${seed.ref.slice(3)}`, failureReason: null },
      decidedAt: decided ? daysAgo(Math.max(seed.received - 1, 0)) : null,
    }
  })
}
