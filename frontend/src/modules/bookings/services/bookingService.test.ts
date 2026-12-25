import { endpoints } from '@/config/endpoints'
import { db, route } from '@/mocks'
import { FormRejection } from '@/shared/errors'
import { authorizeMockApi, http, HttpResponse, mockServer, setupMockApi } from '@/test/mockApi'
import { todayIso } from '@/utils/dates'

import { BookingConflict } from '../errors'
import { bookingService } from './bookingService'

setupMockApi()
beforeEach(authorizeMockApi)

const mockBooking = (ref: string) => db.bookings.find((booking) => booking.bookingRef === ref)!

describe('bookingService', () => {
  it('lists waiting requests newest first, mapped to the module’s model (PP-ROOM-M02)', async () => {
    const page = await bookingService.listBookings({ view: 'waiting' })
    expect(page.items.map((booking) => booking.ref)).toEqual(['BK-10482', 'BK-10479', 'BK-10475', 'BK-10471'])
    expect(page.items[1]).toMatchObject({ status: 'waiting', guestName: 'Marco Rossi', roomName: 'Family Suite', rooms: 2, adults: 4, children: 2, archived: false, cancelledBy: null })
    expect(page.nextCursor).toBeNull()
  })

  it('asks for each list by status and archive flag, with branch and search', async () => {
    const urls: URL[] = []
    mockServer.events.on('request:start', ({ request }) => void urls.push(new URL(request.url)))
    await bookingService.listBookings({ view: 'archived', branchId: 'b-dalat', term: ' novak ' })
    await bookingService.listBookings({ view: 'upcoming' })
    mockServer.events.removeAllListeners()
    expect(Object.fromEntries(urls[0]!.searchParams)).toEqual({ archived: 'true', limit: '20', branchId: 'b-dalat', q: 'novak' })
    expect(Object.fromEntries(urls[1]!.searchParams)).toEqual({ archived: 'false', limit: '20', status: 'CONFIRMED' })
  })

  it('counts each list', async () => {
    expect(await bookingService.countBookings()).toEqual({ waiting: 4, upcoming: 3, past: 2, cancelled: 2, archived: 2 })
    expect(await bookingService.countBookings({ branchId: 'b-hoian' })).toEqual({ waiting: 0, upcoming: 0, past: 0, cancelled: 2, archived: 1 })
  })

  it('reads one booking with its price, discount and held payment', async () => {
    const booking = await bookingService.getBooking('BK-10482')
    expect(booking).toMatchObject({
      nightlyRate: { amount: 15556, currency: 'USD' },
      subtotal: { amount: 46668, currency: 'USD' },
      discount: { name: 'Winter Saver −10%', amount: { amount: 4667, currency: 'USD' } },
      total: { amount: 42001, currency: 'USD' },
      premiumGuest: true,
      payment: { state: 'held' },
    })
  })

  it('approves a waiting request: the payment is released (PP-MONEY-S01)', async () => {
    const booking = await bookingService.approve('BK-10482')
    expect(booking).toMatchObject({ status: 'confirmed', payment: { state: 'released' } })
  })

  it('follows a 202 approval until Booking has confirmed it', async () => {
    let reads = 0
    mockServer.use(
      http.post(route(endpoints.booking.approve, 'ref'), () => HttpResponse.json(mockBooking('BK-10482'), { status: 202 })),
      http.get(route(endpoints.booking.booking, 'ref'), () => {
        reads += 1
        const booking = mockBooking('BK-10482')
        return HttpResponse.json(reads < 2 ? booking : { ...booking, status: 'CONFIRMED' })
      }),
    )
    const booking = await bookingService.approve('BK-10482', { intervalMs: 5 })
    expect(booking.status).toBe('confirmed')
    expect(reads).toBe(2)
  })

  it('turns a booking that moved on into BookingConflict with its latest state', async () => {
    Object.assign(mockBooking('BK-10475'), { status: 'CANCELLED', cancelledBy: 'CUSTOMER' })
    const failure = await bookingService.approve('BK-10475').catch((error: unknown) => error)
    expect(failure).toBeInstanceOf(BookingConflict)
    expect((failure as BookingConflict).current).toMatchObject({ status: 'cancelled', cancelledBy: 'guest' })
  })

  it('declines with a reason; the guest is refunded', async () => {
    const booking = await bookingService.cancel('BK-10479', '  Closed for repairs.  ')
    expect(booking).toMatchObject({ status: 'cancelled', cancelledBy: 'host', cancelReason: 'Closed for repairs.', payment: { state: 'refund-pending' } })
  })

  it('refuses to cancel a stay that has started, and reports a reason that is too long', async () => {
    expect(mockBooking('BK-10463').checkIn < todayIso()).toBe(true)
    await expect(bookingService.cancel('BK-10463')).rejects.toBeInstanceOf(BookingConflict)
    const failure = await bookingService.cancel('BK-10466', 'x'.repeat(501)).catch((error: unknown) => error)
    expect(failure).toBeInstanceOf(FormRejection)
    expect((failure as FormRejection).fields.reason).toBe('Use 500 characters or fewer.')
  })

  it('archives finished bookings only, and puts them back', async () => {
    await expect(bookingService.archive('BK-10482')).rejects.toBeInstanceOf(BookingConflict)
    expect(await bookingService.archive('BK-10458')).toMatchObject({ archived: true, status: 'completed' })
    expect(await bookingService.archive('BK-10458')).toMatchObject({ archived: true })
    expect(await bookingService.unarchive('BK-10458')).toMatchObject({ archived: false, status: 'completed' })
  })

  it('lists one room’s bookings, latest stay first', async () => {
    const page = await bookingService.listRoomBookings('r-family')
    expect(page.items.map((booking) => booking.ref)).toEqual(['BK-10479', 'BK-10463', 'BK-10436'])
  })
})
