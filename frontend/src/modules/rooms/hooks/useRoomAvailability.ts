import { useCallback, useState } from 'react'

import { useApiQuery } from '@/shared/hooks/useApiQuery'
import { addMonths, isoToday, startOfMonth, type IsoDate } from '@/utils/dates'

import { getRoomAvailability, isApiError, type NightAvailability } from '../services'
import { describeRoomError } from './roomErrors'

export type AvailabilityLevel = 'none' | 'low' | 'open' | 'unknown'

export interface RoomAvailabilityState {
  /** First day of the month on show. */
  month: IsoDate
  setMonth: (month: IsoDate) => void
  /** The current month: nights before today can't be sold, so there's nothing earlier to manage. */
  minMonth: IsoDate
  today: IsoDate
  status: 'idle' | 'loading' | 'success' | 'error'
  error: string | null
  /** The Booking service doesn't offer availability yet (proposed endpoint answered 404/501). */
  notOffered: boolean
  reload: () => void
  night: (date: IsoDate) => NightAvailability | undefined
  level: (date: IsoDate) => AvailabilityLevel
}

/** At or below this share of the room's quantity, a night shows as "few left". */
const LOW_SHARE = 0.25

export function availabilityLevel(night: NightAvailability | undefined): AvailabilityLevel {
  if (!night || night.total <= 0) return 'unknown'
  if (night.available <= 0) return 'none'
  return night.available / night.total <= LOW_SHARE ? 'low' : 'open'
}

/** Remaining quantity per night for one room, a month at a time (PP-ROOM-S03 availability). */
export function useRoomAvailability(roomId: string, now: () => Date = () => new Date()): RoomAvailabilityState {
  const [today] = useState(() => isoToday(now()))
  const minMonth = startOfMonth(today)
  const [month, setMonthState] = useState(minMonth)

  const query = useApiQuery(`availability:${roomId}:${month}`, (signal) =>
    getRoomAvailability(roomId, month, addMonths(month, 1), signal),
  )

  const setMonth = useCallback((next: IsoDate) => {
    const first = startOfMonth(next)
    setMonthState(first < minMonth ? minMonth : first)
  }, [minMonth])

  const nights = query.data?.nights
  const night = useCallback((date: IsoDate) => nights?.[date], [nights])
  const level = useCallback((date: IsoDate) => availabilityLevel(nights?.[date]), [nights])

  const notOffered = query.status === 'error' && isApiError(query.error) && (query.error.isNotFound || query.error.status === 501)
  const error =
    query.status !== 'error'
      ? null
      : notOffered
        ? 'Nightly availability is not available yet. It appears here once bookings are connected.'
        : describeRoomError(query.error, 'Availability can’t load right now. Try again.')

  return {
    month,
    setMonth,
    minMonth,
    today,
    status: query.status,
    error,
    notOffered,
    reload: query.reload,
    night,
    level,
  }
}
