import { daysBetween } from '@/utils/dates'

import type { Booking } from './types'

/** One stay drawn on the ledger: which day column it starts in and how many it covers. */
export interface LedgerBar {
  booking: Booking
  /** 0-based column of the first night shown. */
  start: number
  /** Nights shown, clipped to the window. */
  length: number
  /** The stay began before the window or runs past it. */
  clippedStart: boolean
  clippedEnd: boolean
}

/**
 * Places each room's stays on day columns from `from` for `days` nights. Stays that overlap go on
 * separate lanes (a room can have several units), first-fit by check-in.
 */
export function layoutStays(stays: readonly Booking[], from: string, days: number): Map<string, LedgerBar[][]> {
  const byRoom = new Map<string, LedgerBar[][]>()
  const sorted = [...stays].sort((a, b) => a.checkIn.localeCompare(b.checkIn) || a.ref.localeCompare(b.ref))
  for (const booking of sorted) {
    const first = daysBetween(from, booking.checkIn)
    const last = daysBetween(from, booking.checkOut)
    const start = Math.max(0, first)
    const end = Math.min(days, last)
    if (end <= start) continue
    const bar: LedgerBar = { booking, start, length: end - start, clippedStart: first < 0, clippedEnd: last > days }
    const lanes = byRoom.get(booking.roomId) ?? []
    const lane = lanes.find((entries) => entries.every((entry) => entry.start + entry.length <= start))
    if (lane) lane.push(bar)
    else lanes.push([bar])
    byRoom.set(booking.roomId, lanes)
  }
  return byRoom
}

/** Stays that hold a unit tonight (the first column). */
export const staysTonight = (stays: readonly Booking[], today: string) => stays.filter((stay) => stay.checkIn <= today && stay.checkOut > today)
