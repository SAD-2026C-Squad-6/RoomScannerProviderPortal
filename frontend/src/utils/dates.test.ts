import { cx } from './cx'
import {
  addDays,
  addMonths,
  compareIsoDates,
  daysInMonth,
  formatLongDate,
  formatMonth,
  isIsoDate,
  isoToday,
  shiftMonth,
  monthGrid,
  startOfMonth,
  toIsoDate,
  weekdayIndex,
  weekdayNames,
} from './dates'
import { formatMoney } from './money'

describe('dates', () => {
  it('validates ISO dates, including month lengths and leap years', () => {
    expect(isIsoDate('2027-04-12')).toBe(true)
    expect(isIsoDate('2028-02-29')).toBe(true)
    expect(isIsoDate('2027-02-29')).toBe(false)
    expect(isIsoDate('2027-13-01')).toBe(false)
    expect(isIsoDate('2027-4-1')).toBe(false)
    expect(isIsoDate('not a date')).toBe(false)
  })

  it('adds days across month and year ends without time-zone drift', () => {
    expect(addDays('2027-01-31', 1)).toBe('2027-02-01')
    expect(addDays('2026-12-31', 1)).toBe('2027-01-01')
    expect(addDays('2027-03-01', -1)).toBe('2027-02-28')
    expect(addDays('2027-04-12', 0)).toBe('2027-04-12')
  })

  it('moves by months to the first of the month, across years', () => {
    expect(addMonths('2027-01-31', 1)).toBe('2027-02-01')
    expect(addMonths('2027-01-15', -1)).toBe('2026-12-01')
    expect(addMonths('2027-11-03', 14)).toBe('2029-01-01')
    expect(startOfMonth('2027-04-12')).toBe('2027-04-01')
  })

  it('shifts by months keeping the day, clamped to the shorter month', () => {
    expect(shiftMonth('2027-04-09', -1)).toBe('2027-03-09')
    expect(shiftMonth('2027-01-31', 1)).toBe('2027-02-28')
    expect(shiftMonth('2027-12-15', 1)).toBe('2028-01-15')
  })

  it('throws on a malformed date instead of producing a wrong one', () => {
    expect(() => addDays('2027-02-30', 1)).toThrow(RangeError)
  })

  it('knows month lengths and weekdays (Monday = 0)', () => {
    expect(daysInMonth(2027, 2)).toBe(28)
    expect(daysInMonth(2028, 2)).toBe(29)
    expect(daysInMonth(2027, 12)).toBe(31)
    expect(weekdayIndex('2027-04-12')).toBe(0) // Monday
    expect(weekdayIndex('2027-04-18')).toBe(6) // Sunday
  })

  it('builds full Monday-first weeks covering the month', () => {
    const weeks = monthGrid('2027-02-10') // Feb 2027 starts on a Monday, ends on a Sunday
    expect(weeks).toHaveLength(4)
    expect(weeks[0]?.[0]).toEqual({ date: '2027-02-01', day: 1, inMonth: true })
    expect(weeks.flat().every((cell) => cell.inMonth)).toBe(true)

    const april = monthGrid('2027-04-01') // starts on a Thursday
    expect(april[0]?.[0]).toEqual({ date: '2027-03-29', day: 29, inMonth: false })
    expect(april.every((week) => week.length === 7)).toBe(true)
    expect(april.flat().filter((cell) => cell.inMonth)).toHaveLength(30)
  })

  it('formats months, long dates and weekday names', () => {
    expect(formatMonth('2027-04-12')).toBe('April 2027')
    expect(formatLongDate('2027-04-12')).toBe('Monday 12 April 2027')
    expect(weekdayNames()).toEqual(['Mon', 'Tue', 'Wed', 'Thu', 'Fri', 'Sat', 'Sun'])
  })

  it('reads today from the local calendar and compares dates', () => {
    expect(isoToday(new Date(2027, 3, 12, 23, 59))).toBe('2027-04-12')
    expect(toIsoDate(2027, 4, 2)).toBe('2027-04-02')
    expect(compareIsoDates('2027-04-01', '2027-04-02')).toBe(-1)
    expect(compareIsoDates('2027-04-02', '2027-04-02')).toBe(0)
    expect(compareIsoDates('2027-05-01', '2027-04-30')).toBe(1)
  })
})

describe('money', () => {
  it('formats minor units with the currency’s own exponent', () => {
    expect(formatMoney({ amount: 5000, currency: 'USD' })).toMatch(/50\.00/)
    expect(formatMoney({ amount: 500000, currency: 'VND' })).toMatch(/500,000/)
    expect(formatMoney({ amount: 5000, currency: 'VND' })).not.toMatch(/\./)
  })

  it('falls back to the raw amount for an unknown currency code', () => {
    expect(formatMoney({ amount: 12, currency: 'NOPE!' })).toBe('12 NOPE!')
  })
})

describe('cx', () => {
  it('joins truthy class names only', () => {
    expect(cx('a', false, null, undefined, '', 'b')).toBe('a b')
  })
})
