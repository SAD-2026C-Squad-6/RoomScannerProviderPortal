import { layoutStays, staysTonight } from './ledger'
import type { Booking } from './types'

const stay = (ref: string, roomId: string, checkIn: string, checkOut: string): Booking =>
  ({ ref, roomId, checkIn, checkOut, status: 'confirmed' }) as Booking

describe('layoutStays', () => {
  it('places stays on day columns, clipped to the window', () => {
    const lanes = layoutStays([stay('a', 'r1', '2026-12-21', '2026-12-25'), stay('b', 'r1', '2027-01-03', '2027-01-09')], '2026-12-23', 14)
    expect(lanes.get('r1')).toEqual([
      [
        expect.objectContaining({ start: 0, length: 2, clippedStart: true, clippedEnd: false }),
        expect.objectContaining({ start: 11, length: 3, clippedStart: false, clippedEnd: true }),
      ],
    ])
  })

  it('puts overlapping stays on separate lanes and reuses a lane once it frees up', () => {
    const lanes = layoutStays(
      [stay('a', 'r1', '2026-12-23', '2026-12-26'), stay('b', 'r1', '2026-12-24', '2026-12-25'), stay('c', 'r1', '2026-12-26', '2026-12-28')],
      '2026-12-23',
      14,
    )
    expect(lanes.get('r1')!.map((lane) => lane.map((bar) => bar.booking.ref))).toEqual([['a', 'c'], ['b']])
  })

  it('leaves out stays outside the window', () => {
    expect(layoutStays([stay('a', 'r1', '2027-02-01', '2027-02-03')], '2026-12-23', 14).size).toBe(0)
  })
})

describe('staysTonight', () => {
  it('counts stays that hold a unit tonight', () => {
    const stays = [stay('a', 'r1', '2026-12-22', '2026-12-24'), stay('b', 'r1', '2026-12-23', '2026-12-24'), stay('c', 'r1', '2026-12-21', '2026-12-23')]
    expect(staysTonight(stays, '2026-12-23').map((entry) => entry.ref)).toEqual(['a', 'b'])
  })
})
