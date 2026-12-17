import type { ReactNode } from 'react'

import type { CalendarCell, IsoDate } from '@/utils/dates'

export interface DayState {
  isToday: boolean
  isSelected: boolean
  isDisabled: boolean
}

export interface MonthCalendarProps {
  /** Any date in the month on show; the consumer owns which month that is. */
  month: IsoDate
  onMonthChange: (month: IsoDate) => void
  /** Earliest / latest month the user can go to (any date in it). */
  minMonth?: IsoDate
  maxMonth?: IsoDate
  /** Defaults to the browser's today. */
  today?: IsoDate
  selectedDate?: IsoDate | null
  onSelectDate?: (date: IsoDate) => void
  isDateDisabled?: (date: IsoDate) => boolean
  /** Accessible name for a day button; defaults to the long date. */
  getDayLabel?: (date: IsoDate) => string
  /** Content under the day number (e.g. "3 left"). */
  renderDay?: (cell: CalendarCell, state: DayState) => ReactNode
  /** Extra classes per day, e.g. a status tone. */
  getDayClassName?: (cell: CalendarCell, state: DayState) => string | undefined
  /** Accessible name of the calendar grid. */
  label: string
  busy?: boolean
  className?: string
}
