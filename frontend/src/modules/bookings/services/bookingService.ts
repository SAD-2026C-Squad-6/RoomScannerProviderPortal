/** Booking and Payment calls. The only bookings code that knows booking URLs and DTOs. */
import { endpoints, requestPolicies } from '@/config/endpoints'
import type { BookingCountsDto, BookingDetailDto, BookingPageDto, CancelBookingRequest } from '@/shared/contract'
import { toFormRejection } from '@/shared/errors'
import { http, isApiError } from '@/shared/http'

import { BookingConflict } from '../errors'
import type { Booking, BookingCounts, BookingDetails, BookingFilters, BookingPage, StayWindow } from '../types'
import { isBookingDetailDto, toBooking, toBookingDetails, viewQuery } from './mappers'

const PAGE_SIZE = 20

/** A 409 on a booking means it moved on; anything else passes through for the generic messages. */
function toBookingError(error: unknown): unknown {
  if (isApiError(error) && error.kind === 'http' && error.status === 409 && !error.isVersionConflict) {
    const current = error.current
    return new BookingConflict(isBookingDetailDto(current) ? toBookingDetails(current) : null, { cause: error })
  }
  return toFormRejection(error, { fieldNames: { reason: 'reason' } })
}

const wait = (ms: number) => new Promise<void>((resolve) => setTimeout(resolve, ms))

const toPage = (page: BookingPageDto): BookingPage => ({ items: page.items.map(toBooking), nextCursor: page.nextCursor })

export const bookingService = {
  /** One workflow list (PP-ROOM-M02). Booking sorts it: the newest waiting request comes first. */
  async listBookings(filters: BookingFilters, options: { cursor?: string; window?: StayWindow; limit?: number; signal?: AbortSignal } = {}): Promise<BookingPage> {
    const { status, archived } = viewQuery[filters.view]
    const query: Record<string, string | number | boolean> = { archived, limit: options.limit ?? PAGE_SIZE }
    if (status) query.status = status
    if (filters.branchId) query.branchId = filters.branchId
    if (filters.term?.trim()) query.q = filters.term.trim()
    if (options.window) {
      query.from = options.window.from
      query.to = options.window.to
    }
    if (options.cursor) query.cursor = options.cursor
    return toPage(await http.get<BookingPageDto>(endpoints.booking.bookings, { query, signal: options.signal }))
  },

  /**
   * Every waiting and confirmed stay that overlaps the window, for the Today ledger. Follows the
   * cursor to the end (at most `maxPages` pages of 50 per list).
   */
  async listStays(window: StayWindow, options: { branchId?: string; signal?: AbortSignal; maxPages?: number } = {}): Promise<Booking[]> {
    const { branchId, signal, maxPages = 10 } = options
    const collect = async (view: 'waiting' | 'upcoming') => {
      const stays: Booking[] = []
      let cursor: string | undefined
      for (let page = 0; page < maxPages; page += 1) {
        const result = await bookingService.listBookings({ view, branchId }, { window, cursor, limit: 50, signal })
        stays.push(...result.items)
        if (!result.nextCursor) break
        cursor = result.nextCursor
      }
      return stays
    }
    const [waiting, confirmed] = await Promise.all([collect('waiting'), collect('upcoming')])
    return [...confirmed, ...waiting]
  },

  /** How many bookings each list holds, for the tabs and the nav badge. */
  async countBookings(options: { branchId?: string; signal?: AbortSignal } = {}): Promise<BookingCounts> {
    const query = options.branchId ? { branchId: options.branchId } : undefined
    const counts = await http.get<BookingCountsDto>(endpoints.booking.counts, { query, signal: options.signal })
    return { waiting: counts.pendingApproval, upcoming: counts.confirmed, past: counts.completed, cancelled: counts.cancelled, archived: counts.archived }
  },

  async getBooking(ref: string, signal?: AbortSignal): Promise<BookingDetails> {
    return toBookingDetails(await http.get<BookingDetailDto>(endpoints.booking.booking(ref), { signal }))
  },

  /** One room's bookings, latest stay first (the room's history on its page). */
  async listRoomBookings(roomId: string, options: { cursor?: string; signal?: AbortSignal } = {}): Promise<BookingPage> {
    const query: Record<string, string | number> = { limit: PAGE_SIZE }
    if (options.cursor) query.cursor = options.cursor
    return toPage(await http.get<BookingPageDto>(endpoints.booking.roomBookings(roomId), { query, signal: options.signal }))
  },

  /**
   * Confirms a waiting request (PP-MONEY-S01); Booking releases the guest's held payment to the
   * host, so nothing is charged twice. A 202 means the release is still running: re-read until the
   * booking leaves "waiting". Not resent automatically.
   */
  async approve(ref: string, { intervalMs = 1000, timeoutMs = 20_000 }: { intervalMs?: number; timeoutMs?: number } = {}): Promise<BookingDetails> {
    let response
    try {
      response = await http.request<BookingDetailDto>('POST', endpoints.booking.approve(ref))
    } catch (error) {
      throw toBookingError(error)
    }
    let booking = toBookingDetails(response.data)
    const deadline = Date.now() + timeoutMs
    while (response.status === 202 && booking.status === 'waiting' && Date.now() + intervalMs <= deadline) {
      await wait(intervalMs)
      booking = await bookingService.getBooking(ref)
    }
    return booking
  },

  /** Declines a waiting request or cancels a confirmed stay; the guest's payment is refunded. */
  async cancel(ref: string, reason?: string): Promise<BookingDetails> {
    const body: CancelBookingRequest = reason?.trim() ? { reason: reason.trim() } : {}
    try {
      return toBookingDetails(await http.post<BookingDetailDto>(endpoints.booking.cancel(ref), body))
    } catch (error) {
      throw toBookingError(error)
    }
  },

  /** Puts a finished or cancelled booking away from the lists; its status doesn't change. */
  async archive(ref: string): Promise<BookingDetails> {
    try {
      return toBookingDetails(await http.post<BookingDetailDto>(endpoints.booking.archive(ref), undefined, requestPolicies.bookingFlag))
    } catch (error) {
      throw toBookingError(error)
    }
  },

  async unarchive(ref: string): Promise<BookingDetails> {
    try {
      return toBookingDetails(await http.post<BookingDetailDto>(endpoints.booking.unarchive(ref), undefined, requestPolicies.bookingFlag))
    } catch (error) {
      throw toBookingError(error)
    }
  },
}
