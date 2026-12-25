/**
 * Date-only helpers on ISO strings (`2027-04-12`). Stay dates have no time zone, so they are
 * never passed to `new Date(iso)` (UTC parsing would shift the day in UTC+7). All arithmetic
 * runs on UTC midnights and converts straight back to a string.
 */

export type IsoDate = string

const ISO_DATE = /^(\d{4})-(\d{2})-(\d{2})$/
const DAY_MS = 86_400_000

export function isIsoDate(value: string): boolean {
  const match = ISO_DATE.exec(value)
  if (!match) return false
  const [, y, m, d] = match.map(Number) as [number, number, number, number]
  return m >= 1 && m <= 12 && d >= 1 && d <= daysInMonth(y, m)
}

function parts(iso: IsoDate): [year: number, month: number, day: number] {
  if (!isIsoDate(iso)) throw new RangeError(`Not an ISO date: ${iso}`)
  const [y, m, d] = iso.split('-').map(Number) as [number, number, number]
  return [y, m, d]
}

const pad = (n: number, width = 2) => String(n).padStart(width, '0')

/** `month` is 1–12. */
export function toIsoDate(year: number, month: number, day: number): IsoDate {
  return `${pad(year, 4)}-${pad(month)}-${pad(day)}`
}

function fromUtcMs(ms: number): IsoDate {
  const date = new Date(ms)
  return toIsoDate(date.getUTCFullYear(), date.getUTCMonth() + 1, date.getUTCDate())
}

function toUtcMs(iso: IsoDate): number {
  const [y, m, d] = parts(iso)
  return Date.UTC(y, m - 1, d)
}

/** `month` is 1–12. */
export function daysInMonth(year: number, month: number): number {
  return new Date(Date.UTC(year, month, 0)).getUTCDate()
}

export function addDays(iso: IsoDate, days: number): IsoDate {
  return fromUtcMs(toUtcMs(iso) + days * DAY_MS)
}

/** First day of the month containing `iso`. */
export function startOfMonth(iso: IsoDate): IsoDate {
  const [y, m] = parts(iso)
  return toIsoDate(y, m, 1)
}

/** First day of the month `months` away from the month containing `iso`. */
export function addMonths(iso: IsoDate, months: number): IsoDate {
  const [y, m] = parts(iso)
  const index = y * 12 + (m - 1) + months
  return toIsoDate(Math.floor(index / 12), (index % 12) + 1, 1)
}

/** The same day `months` away, clamped to the target month's length (31 Jan + 1 → 28 Feb). */
export function shiftMonth(iso: IsoDate, months: number): IsoDate {
  const [, , d] = parts(iso)
  const [y, m] = parts(addMonths(iso, months))
  return toIsoDate(y, m, Math.min(d, daysInMonth(y, m)))
}

/** Day of the week, Monday = 0 … Sunday = 6. */
export function weekdayIndex(iso: IsoDate): number {
  return (new Date(toUtcMs(iso)).getUTCDay() + 6) % 7
}

/** Today in the browser's local calendar (not UTC). */
export function isoToday(now: Date = new Date()): IsoDate {
  return toIsoDate(now.getFullYear(), now.getMonth() + 1, now.getDate())
}

export function compareIsoDates(a: IsoDate, b: IsoDate): number {
  return a < b ? -1 : a > b ? 1 : 0
}

export interface CalendarCell {
  date: IsoDate
  day: number
  inMonth: boolean
}

/**
 * The weeks (Monday first) that cover the month containing `iso`, padded with the
 * neighbouring months' days so every week has seven cells.
 */
export function monthGrid(iso: IsoDate): CalendarCell[][] {
  const first = startOfMonth(iso)
  const [y, m] = parts(first)
  const last = toIsoDate(y, m, daysInMonth(y, m))
  const gridStart = addDays(first, -weekdayIndex(first))
  const gridEnd = addDays(last, 6 - weekdayIndex(last))

  const weeks: CalendarCell[][] = []
  for (let cursor = gridStart; compareIsoDates(cursor, gridEnd) <= 0; ) {
    const week: CalendarCell[] = []
    for (let i = 0; i < 7; i += 1) {
      const [, cm, cd] = parts(cursor)
      week.push({ date: cursor, day: cd, inMonth: cm === m })
      cursor = addDays(cursor, 1)
    }
    weeks.push(week)
  }
  return weeks
}

const monthFormat = new Intl.DateTimeFormat('en-GB', { month: 'long', year: 'numeric', timeZone: 'UTC' })
const longFormat = new Intl.DateTimeFormat('en-GB', {
  weekday: 'long',
  day: 'numeric',
  month: 'long',
  year: 'numeric',
  timeZone: 'UTC',
})
const weekdayFormat = new Intl.DateTimeFormat('en-GB', { weekday: 'short', timeZone: 'UTC' })

/** "April 2027". */
export function formatMonth(iso: IsoDate): string {
  return monthFormat.format(toUtcMs(iso))
}

/** "Monday 12 April 2027". */
export function formatLongDate(iso: IsoDate): string {
  return longFormat.format(toUtcMs(iso)).replace(',', '')
}

/** Short weekday names, Monday first: ["Mon", …, "Sun"]. */
export function weekdayNames(): string[] {
  // 2024-01-01 was a Monday.
  return Array.from({ length: 7 }, (_, i) => weekdayFormat.format(Date.UTC(2024, 0, 1 + i)))
}
