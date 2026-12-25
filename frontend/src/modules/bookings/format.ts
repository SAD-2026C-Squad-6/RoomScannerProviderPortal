import { bookingStatusDisplay } from '@/config/reference'
import { daysBetween } from '@/utils/dates'

import type { Booking } from './types'

const plural = (count: number, one: string, many: string) => `${count} ${count === 1 ? one : many}`

export const nightsText = (nights: number) => plural(nights, 'night', 'nights')

/** "2 adults, 1 child". */
export function guestsText({ adults, children }: Pick<Booking, 'adults' | 'children'>): string {
  const parts = [plural(adults, 'adult', 'adults')]
  if (children > 0) parts.push(plural(children, 'child', 'children'))
  return parts.join(', ')
}

/** "Family Suite ×2" when more than one unit was booked. */
export const roomText = ({ roomName, rooms }: Pick<Booking, 'roomName' | 'rooms'>) => (rooms > 1 ? `${roomName} ×${rooms}` : roomName)

/** Flags a guest who arrives today or tomorrow; requests never expire, so nothing else is urgent. */
export function arrivalText(checkIn: string, today: string): string | null {
  const days = daysBetween(today, checkIn)
  if (days <= 0) return 'Checks in today'
  if (days === 1) return 'Checks in tomorrow'
  return null
}

export function statusDisplay(booking: Pick<Booking, 'status' | 'cancelledBy'>) {
  if (booking.status !== 'cancelled') return bookingStatusDisplay[booking.status]
  return booking.cancelledBy === 'guest' ? bookingStatusDisplay['cancelled-by-guest'] : bookingStatusDisplay['cancelled-by-host']
}
