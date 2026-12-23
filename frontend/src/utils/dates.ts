/** Dates as hosts read them: "2 Nov 2026". Times are shown in the viewer's zone unless one is given. */

const dateFormats = new Map<string, Intl.DateTimeFormat>()

function dateFormat(timeZone?: string): Intl.DateTimeFormat {
  const key = timeZone ?? ''
  let format = dateFormats.get(key)
  if (!format) {
    format = new Intl.DateTimeFormat('en-GB', { day: 'numeric', month: 'short', year: 'numeric', timeZone })
    dateFormats.set(key, format)
  }
  return format
}

/** "2 Nov 2026"; an empty string for a value that isn't a date. */
export function formatDate(value: string | Date, timeZone?: string): string {
  const date = typeof value === 'string' ? new Date(value) : value
  return Number.isNaN(date.getTime()) ? '' : dateFormat(timeZone).format(date)
}

// Stay dates are calendar days (YYYY-MM-DD) with no time zone: they're read and shown as UTC days.

const MS_PER_DAY = 86_400_000
const dayFormat = new Intl.DateTimeFormat('en-GB', { day: 'numeric', month: 'short', timeZone: 'UTC' })
const weekdayFormat = new Intl.DateTimeFormat('en-GB', { weekday: 'short', day: 'numeric', month: 'short', timeZone: 'UTC' })

function calendarDay(value: string): number {
  const [year, month, day] = value.split('-').map(Number)
  return Date.UTC(year ?? NaN, (month ?? NaN) - 1, day ?? NaN)
}

/** Today's calendar date where the viewer is, as YYYY-MM-DD. */
export function todayIso(now: Date = new Date()): string {
  const pad = (part: number) => String(part).padStart(2, '0')
  return `${now.getFullYear()}-${pad(now.getMonth() + 1)}-${pad(now.getDate())}`
}

/** The calendar date `days` after `date` (YYYY-MM-DD). */
export function addDays(date: string, days: number): string {
  return new Date(calendarDay(date) + days * MS_PER_DAY).toISOString().slice(0, 10)
}

/** Whole days from `from` to `to`: 1 for tomorrow, 0 for the same day, negative for the past. */
export function daysBetween(from: string, to: string): number {
  return Math.round((calendarDay(to) - calendarDay(from)) / MS_PER_DAY)
}

/** "Sun 20 Dec". */
export function formatDay(date: string): string {
  const time = calendarDay(date)
  return Number.isNaN(time) ? '' : weekdayFormat.format(time)
}

/** The design's stay range: "20 to 23 Dec", or "30 Dec to 2 Jan" across months. */
export function formatStay(checkIn: string, checkOut: string): string {
  const start = calendarDay(checkIn)
  const end = calendarDay(checkOut)
  if (Number.isNaN(start) || Number.isNaN(end)) return ''
  const [startDay, startMonth] = dayFormat.format(start).split(' ')
  const endText = dayFormat.format(end)
  return startMonth === endText.split(' ')[1] ? `${startDay} to ${endText}` : `${dayFormat.format(start)} to ${endText}`
}

/** "Wednesday 23 December", for page eyebrows. */
export function formatLongDay(date: Date = new Date()): string {
  return new Intl.DateTimeFormat('en-GB', { weekday: 'long', day: 'numeric', month: 'long' }).format(date)
}
