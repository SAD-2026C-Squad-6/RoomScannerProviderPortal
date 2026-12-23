import { formatDate } from './dates'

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
