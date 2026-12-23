import { http, HttpResponse } from 'msw'

import { endpoints } from '@/config/endpoints'
import type { BookingCountsDto, BookingDetailDto, BookingPageDto, BookingStatusDto, BookingSummaryDto, CancelBookingRequest } from '@/shared/contract'
import { matchesSearch } from '@/utils/search'
import { todayIso } from '@/utils/dates'

import { db } from '../db'
import { apiError, invalidPaging, latency, mockTiming, notFound, nowIso, paginate, readJson, requireAuth, route, serviceDown } from '../respond'

const STATUSES: readonly BookingStatusDto[] = ['PENDING_APPROVAL', 'CONFIRMED', 'CANCELLED', 'COMPLETED']

const guard = (request: Request) => requireAuth(request) ?? serviceDown('booking')

function summary(booking: BookingDetailDto): BookingSummaryDto {
  const { nightlyRate: _rate, subtotal: _subtotal, discount: _discount, membershipTier: _tier, cancelReason: _reason, payment: _payment, decidedAt: _decided, ...rest } = booking
  return rest
}

const findBooking = (ref: string) => db.bookings.find((booking) => booking.bookingRef === ref)

const stateChanged = (booking: BookingDetailDto, message: string) =>
  HttpResponse.json({ code: 'BOOKING_STATE_CHANGED', message, current: booking }, { status: 409 })

/** Waiting: newest request first (PP-ROOM-M02). Upcoming: soonest stay. Others: latest stay first. */
function sortFor(status: string | null, archived: boolean) {
  if (archived) return (a: BookingDetailDto, b: BookingDetailDto) => (b.archivedAt ?? '').localeCompare(a.archivedAt ?? '')
  if (status === 'PENDING_APPROVAL') return (a: BookingDetailDto, b: BookingDetailDto) => b.receivedAt.localeCompare(a.receivedAt)
  if (status === 'CONFIRMED') return (a: BookingDetailDto, b: BookingDetailDto) => a.checkIn.localeCompare(b.checkIn)
  return (a: BookingDetailDto, b: BookingDetailDto) => b.checkIn.localeCompare(a.checkIn)
}

export const bookingHandlers = [
  http.get(endpoints.booking.counts, async ({ request }) => {
    await latency()
    const blocked = guard(request)
    if (blocked) return blocked
    const branchId = new URL(request.url).searchParams.get('branchId')
    const inBranch = db.bookings.filter((booking) => !branchId || booking.branchId === branchId)
    const count = (status: BookingStatusDto) => inBranch.filter((booking) => booking.status === status && !booking.archivedAt).length
    const body: BookingCountsDto = {
      pendingApproval: count('PENDING_APPROVAL'),
      confirmed: count('CONFIRMED'),
      completed: count('COMPLETED'),
      cancelled: count('CANCELLED'),
      archived: inBranch.filter((booking) => booking.archivedAt).length,
    }
    return HttpResponse.json(body)
  }),

  http.get(endpoints.booking.bookings, async ({ request }) => {
    await latency()
    const blocked = guard(request)
    if (blocked) return blocked
    const url = new URL(request.url)
    const query = url.searchParams
    const status = query.get('status')
    if (status && !STATUSES.includes(status as BookingStatusDto)) return apiError(400, 'INVALID_REQUEST', 'Unknown status.', [{ field: 'status', issue: 'Not a booking status.' }])
    const archived = query.get('archived') === 'true'
    const term = query.get('q')?.trim() ?? ''
    const from = query.get('from')
    const to = query.get('to')
    const matching = db.bookings
      .filter(
        (booking) =>
          Boolean(booking.archivedAt) === archived &&
          (!status || booking.status === status) &&
          (!query.get('branchId') || booking.branchId === query.get('branchId')) &&
          (!query.get('roomId') || booking.roomId === query.get('roomId')) &&
          (!from || booking.checkOut > from) &&
          (!to || booking.checkIn < to) &&
          (!term || matchesSearch(term, `${booking.guestName} ${booking.bookingRef}`)),
      )
      .sort(sortFor(status, archived))
    const page = paginate(matching, url)
    if (!page) return invalidPaging()
    const body: BookingPageDto = { items: page.items.map(summary), nextCursor: page.nextCursor }
    return HttpResponse.json(body)
  }),

  http.get(route(endpoints.booking.roomBookings, 'roomId'), async ({ request, params }) => {
    await latency()
    const blocked = guard(request)
    if (blocked) return blocked
    const url = new URL(request.url)
    const matching = db.bookings.filter((booking) => booking.roomId === params.roomId).sort((a, b) => b.checkIn.localeCompare(a.checkIn))
    const page = paginate(matching, url)
    if (!page) return invalidPaging()
    const body: BookingPageDto = { items: page.items.map(summary), nextCursor: page.nextCursor }
    return HttpResponse.json(body)
  }),

  http.get(route(endpoints.booking.booking, 'bookingRef'), async ({ request, params }) => {
    await latency()
    const blocked = guard(request)
    if (blocked) return blocked
    const booking = findBooking(String(params.bookingRef))
    return booking ? HttpResponse.json(booking) : notFound()
  }),

  // Only the receptionist approves (PP-MONEY-S01): the held payment is released to the host.
  http.post(route(endpoints.booking.approve, 'bookingRef'), async ({ request, params }) => {
    await latency()
    const blocked = guard(request)
    if (blocked) return blocked
    const booking = findBooking(String(params.bookingRef))
    if (!booking) return notFound()
    if (booking.status !== 'PENDING_APPROVAL') return stateChanged(booking, 'This booking is no longer waiting for an answer.')
    Object.assign(booking, { status: 'CONFIRMED', decidedAt: nowIso(), payment: { ...booking.payment, status: 'RELEASED' } })
    return HttpResponse.json(booking)
  }),

  // Declines a waiting request or cancels a confirmed stay before it starts; the payment is refunded.
  http.post(route(endpoints.booking.cancel, 'bookingRef'), async ({ request, params }) => {
    await latency()
    const blocked = guard(request)
    if (blocked) return blocked
    const booking = findBooking(String(params.bookingRef))
    if (!booking) return notFound()
    const body = await readJson<CancelBookingRequest>(request)
    const reason = body?.reason?.trim() ?? ''
    if (reason.length > 500) return apiError(400, 'INVALID_REQUEST', 'The reason is too long.', [{ field: 'reason', issue: 'Use 500 characters or fewer.' }])
    const startsLater = booking.checkIn > todayIso()
    if (!(booking.status === 'PENDING_APPROVAL' || (booking.status === 'CONFIRMED' && startsLater)))
      return stateChanged(booking, 'This booking can no longer be cancelled.')
    Object.assign(booking, {
      status: 'CANCELLED',
      cancelledBy: 'PROVIDER',
      cancelReason: reason || null,
      decidedAt: nowIso(),
      payment: { ...booking.payment, status: 'REFUND_PENDING' },
    })
    // Stripe reports the refund a little later.
    setTimeout(() => {
      if (booking.payment.status === 'REFUND_PENDING') booking.payment = { ...booking.payment, status: 'REFUNDED' }
    }, mockTiming.settleMs)
    return HttpResponse.json(booking)
  }),

  // Workflow archive (PP-ROOM-M02): hides finished bookings from the lists; status stays.
  http.post(route(endpoints.booking.archive, 'bookingRef'), async ({ request, params }) => {
    await latency()
    const blocked = guard(request)
    if (blocked) return blocked
    const booking = findBooking(String(params.bookingRef))
    if (!booking) return notFound()
    if (booking.status !== 'COMPLETED' && booking.status !== 'CANCELLED') return stateChanged(booking, 'Only finished or cancelled bookings can be archived.')
    booking.archivedAt ??= nowIso()
    return HttpResponse.json(booking)
  }),

  http.post(route(endpoints.booking.unarchive, 'bookingRef'), async ({ request, params }) => {
    await latency()
    const blocked = guard(request)
    if (blocked) return blocked
    const booking = findBooking(String(params.bookingRef))
    if (!booking) return notFound()
    booking.archivedAt = null
    return HttpResponse.json(booking)
  }),
]
