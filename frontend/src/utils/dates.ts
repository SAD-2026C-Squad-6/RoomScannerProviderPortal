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
