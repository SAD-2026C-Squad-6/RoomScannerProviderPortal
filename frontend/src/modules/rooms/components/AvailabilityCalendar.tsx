import { useState } from 'react'

import { MonthCalendar } from '@/headless/MonthCalendar'
import { addMonths, formatLongDate, type IsoDate } from '@/utils/dates'

import { useRoomAvailability, type AvailabilityLevel } from '../hooks'
import { ErrorNotice, RoomSection } from './RoomSection'
import { notice } from './rooms.styles'

/** How far ahead the provider can look: a year of stays. */
const MONTHS_AHEAD = 12

const levelStyles: Record<AvailabilityLevel, { day: string; label: string; swatch: string }> = {
  open: { day: 'border-transparent bg-[#DCEDE6] text-[#1F5A4A] enabled:hover:border-ink', label: 'Rooms free', swatch: 'bg-[#DCEDE6]' },
  low: { day: 'border-transparent bg-[#FCF0D4] text-ink enabled:hover:border-ink', label: 'Few left', swatch: 'bg-[#FCF0D4]' },
  none: { day: 'border-transparent bg-[#FBE7E7] text-danger enabled:hover:border-ink', label: 'Sold out', swatch: 'bg-[#FBE7E7]' },
  unknown: { day: 'border-transparent bg-sunken text-ink-3 enabled:hover:border-ink', label: 'No data or past', swatch: 'bg-sunken ring-1 ring-line' },
}

interface AvailabilityCalendarProps {
  roomId: string
  roomName: string
}

/** Rooms left per night for one room (PP-ROOM-S03), a month at a time. */
export function AvailabilityCalendar({ roomId, roomName }: AvailabilityCalendarProps) {
  const availability = useRoomAvailability(roomId)
  const [selected, setSelected] = useState<IsoDate | null>(null)
  const loading = availability.status === 'loading'

  const describe = (date: IsoDate) => {
    const night = availability.night(date)
    if (date < availability.today) return `${formatLongDate(date)}: past`
    if (!night) return `${formatLongDate(date)}: ${loading ? 'loading' : 'no availability data'}`
    return `${formatLongDate(date)}: ${night.available} of ${night.total} rooms left`
  }

  const selectedNight = selected ? availability.night(selected) : undefined

  return (
    <RoomSection title="Availability" description="Rooms left for each night. Select a night for details.">
      {availability.error &&
        (availability.notOffered ? (
          <p className={notice.info}>{availability.error}</p>
        ) : (
          <ErrorNotice message={availability.error} onRetry={availability.reload} />
        ))}

      <MonthCalendar
        label={`Availability of ${roomName}`}
        month={availability.month}
        onMonthChange={(month) => {
          availability.setMonth(month)
          setSelected(null)
        }}
        minMonth={availability.minMonth}
        maxMonth={addMonths(availability.minMonth, MONTHS_AHEAD - 1)}
        today={availability.today}
        selectedDate={selected}
        onSelectDate={setSelected}
        isDateDisabled={(date) => date < availability.today}
        getDayLabel={describe}
        busy={loading}
        getDayClassName={(cell) => levelStyles[cell.date < availability.today ? 'unknown' : availability.level(cell.date)].day}
        renderDay={(cell) => {
          const night = availability.night(cell.date)
          if (!night || cell.date < availability.today) return null
          return (
            <span className="text-[11px] font-semibold leading-tight sm:text-xs" aria-hidden="true">
              {night.available}
              <span className="hidden sm:inline"> left</span>
            </span>
          )
        }}
      />

      <ul className="m-0 flex list-none flex-wrap gap-x-4 gap-y-1 p-0 text-meta text-ink-2" aria-label="Legend">
        {(['open', 'low', 'none', 'unknown'] as const).map((level) => (
          <li key={level} className="flex items-center gap-1.5">
            <span className={`size-3.5 rounded ${levelStyles[level].swatch}`} aria-hidden="true" />
            {levelStyles[level].label}
          </li>
        ))}
      </ul>

      <p role="status" aria-live="polite" className="m-0 min-h-5 text-sm font-semibold text-ink">
        {loading ? 'Loading availability…' : selected ? describe(selected) + (selectedNight && selectedNight.available === 0 ? '. Sold out.' : '.') : ''}
      </p>
    </RoomSection>
  )
}
