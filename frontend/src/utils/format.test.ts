import { describe, expect, it } from 'vitest'

import { addDays, daysBetween, formatDate, formatDay, formatLongDay, formatMoney, formatStay, todayDate } from './format'

describe('formatMoney', () => {
  it('reads the amount as minor units and drops ".00" on whole amounts', () => {
    expect(formatMoney({ amount: 15556, currency: 'USD' })).toBe('$155.56')
    expect(formatMoney({ amount: 14000, currency: 'USD' })).toBe('$140')
  })

  it('uses the currency’s own minor unit (VND has none)', () => {
    expect(formatMoney({ amount: 850000, currency: 'VND' })).toBe('₫850,000')
  })
})

describe('formatDate', () => {
  it('writes day, short month and year', () => {
    expect(formatDate('2026-12-08T12:00:00Z')).toBe('8 Dec 2026')
  })
})

describe('stay dates', () => {
  it('counts and adds whole days, across months and years', () => {
    expect(daysBetween('2026-12-30', '2027-01-02')).toBe(3)
    expect(daysBetween('2026-12-13', '2026-12-10')).toBe(-3)
    expect(addDays('2026-12-30', 3)).toBe('2027-01-02')
  })

  it('writes days and stays the way the design does', () => {
    expect(formatDay('2026-12-19')).toBe('Sat 19 Dec')
    expect(formatLongDay('2026-12-13')).toBe('Sunday 13 December')
    expect(formatStay('2026-12-20', '2026-12-23')).toBe('20 to 23 Dec')
    expect(formatStay('2026-12-30', '2027-01-02')).toBe('30 Dec to 2 Jan')
  })

  it('takes today from the reader\'s clock', () => {
    expect(todayDate(new Date(2026, 11, 3, 23, 30))).toBe('2026-12-03')
  })
})
