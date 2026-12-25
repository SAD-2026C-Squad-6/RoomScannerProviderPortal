import { addDays, daysBetween, formatDate, formatDay, formatStay, todayIso } from './dates'

describe('formatDate', () => {
  it('reads as day, short month and year', () => {
    expect(formatDate('2026-11-02T08:30:00Z', 'UTC')).toBe('2 Nov 2026')
  })

  it('uses the given time zone', () => {
    expect(formatDate('2026-11-02T20:30:00Z', 'Asia/Ho_Chi_Minh')).toBe('3 Nov 2026')
  })

  it('is empty for a value that isn’t a date', () => {
    expect(formatDate('soon')).toBe('')
  })
})

describe('stay dates', () => {
  it('formats a stay within a month and across months', () => {
    expect(formatStay('2026-12-20', '2026-12-23')).toBe('20 to 23 Dec')
    expect(formatStay('2026-12-30', '2027-01-02')).toBe('30 Dec to 2 Jan')
    expect(formatStay('nope', '2027-01-02')).toBe('')
  })

  it('counts and adds calendar days without time zone drift', () => {
    expect(daysBetween('2026-12-23', '2026-12-24')).toBe(1)
    expect(daysBetween('2026-12-23', '2026-12-23')).toBe(0)
    expect(daysBetween('2027-03-27', '2027-03-29')).toBe(2)
    expect(addDays('2026-12-30', 3)).toBe('2027-01-02')
    expect(formatDay('2026-12-20')).toBe('Sun 20 Dec')
  })

  it('reads today in the viewer’s calendar', () => {
    expect(todayIso(new Date(2026, 11, 23, 23, 30))).toBe('2026-12-23')
  })
})
