/** Contract Money: a whole number of minor units (cents for USD) and an ISO 4217 currency. */
export interface MoneyValue {
  amount: number
  currency: string
}

export function formatMoney({ amount, currency }: MoneyValue): string {
  const digits = new Intl.NumberFormat('en-US', { style: 'currency', currency }).resolvedOptions().maximumFractionDigits ?? 2
  const value = amount / 10 ** digits
  return new Intl.NumberFormat('en-US', {
    style: 'currency',
    currency,
    minimumFractionDigits: Number.isInteger(value) ? 0 : digits,
    maximumFractionDigits: digits,
  }).format(value)
}

export function formatDate(iso: string): string {
  return new Date(iso).toLocaleDateString('en-GB', { day: 'numeric', month: 'short', year: 'numeric' })
}

// Stay dates are calendar dates (YYYY-MM-DD) with no time zone, so they are read and shown as UTC.
const DAY_MS = 86_400_000
const utc = (date: string) => Date.parse(`${date}T00:00:00Z`)
const show = (date: string, options: Intl.DateTimeFormatOptions) =>
  new Date(utc(date)).toLocaleDateString('en-GB', { ...options, timeZone: 'UTC' })

/** Today in the reader's time zone, as YYYY-MM-DD. */
export function todayDate(now: Date = new Date()): string {
  const pad = (n: number) => String(n).padStart(2, '0')
  return `${now.getFullYear()}-${pad(now.getMonth() + 1)}-${pad(now.getDate())}`
}

/** Whole days from one calendar date to another; negative when `to` is earlier. */
export function daysBetween(from: string, to: string): number {
  return Math.round((utc(to) - utc(from)) / DAY_MS)
}

/** The calendar date `days` after `date`. */
export function addDays(date: string, days: number): string {
  return new Date(utc(date) + days * DAY_MS).toISOString().slice(0, 10)
}

/** "1 Dec 2026", for a calendar date. */
export function formatCalendarDate(date: string): string {
  return show(date, { day: 'numeric', month: 'short', year: 'numeric' })
}

/** "Sat 19 Dec" */
export function formatDay(date: string): string {
  return show(date, { weekday: 'short', day: 'numeric', month: 'short' })
}

/** "Sunday 13 December" */
export function formatLongDay(date: string): string {
  return show(date, { weekday: 'long', day: 'numeric', month: 'long' })
}

/** "20 to 23 Dec", or "30 Dec to 2 Jan" when the stay crosses a month. */
export function formatStay(checkIn: string, checkOut: string): string {
  const end = show(checkOut, { day: 'numeric', month: 'short' })
  const sameMonth = checkIn.slice(0, 7) === checkOut.slice(0, 7)
  return `${sameMonth ? show(checkIn, { day: 'numeric' }) : show(checkIn, { day: 'numeric', month: 'short' })} to ${end}`
}
