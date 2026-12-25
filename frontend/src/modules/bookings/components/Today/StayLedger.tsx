import type { ReactNode } from 'react'
import { Link } from 'react-router-dom'

import { paths } from '@/config/routes'
import { cardStyles } from '@/ui'
import { cx } from '@/utils/cx'
import { addDays, formatStay } from '@/utils/dates'

import { layoutStays, staysTonight, type LedgerBar } from '../../ledger'
import type { Booking } from '../../types'

export interface LedgerRoom {
  id: string
  name: string
  photoUrl?: string | null
}

export interface StayLedgerProps {
  rooms: readonly LedgerRoom[]
  stays: readonly Booking[]
  /** First night shown (today), YYYY-MM-DD. */
  from: string
  days?: number
  /** Controls beside the title, e.g. the branch picker. */
  controls?: ReactNode
}

const GAP_PX = 6
const weekday = new Intl.DateTimeFormat('en-GB', { weekday: 'short', timeZone: 'UTC' })

function position(bar: LedgerBar, days: number) {
  return {
    left: `calc(${(bar.start / days) * 100}% + ${(bar.start * GAP_PX) / days}px)`,
    width: `calc(${(bar.length / days) * 100}% + ${(bar.length * GAP_PX) / days - GAP_PX}px)`,
  }
}

function Bar({ bar, days }: { bar: LedgerBar; days: number }) {
  const { booking } = bar
  const waiting = booking.status === 'waiting'
  const label = `${booking.guestName}, ${waiting ? 'waiting for your answer' : 'booked'}, ${formatStay(booking.checkIn, booking.checkOut)}`
  return (
    <Link
      to={paths.booking(booking.ref)}
      aria-label={label}
      style={position(bar, days)}
      className={cx(
        'absolute inset-y-0 flex items-center overflow-hidden rounded-lg px-3 text-[13px] whitespace-nowrap no-underline',
        waiting ? 'bg-sage-50 font-semibold text-sage-800 shadow-[inset_0_0_0_1.5px_var(--color-sage-600)]' : 'bg-ink font-medium text-white',
        bar.clippedStart && 'rounded-l-none',
        bar.clippedEnd && 'rounded-r-none',
      )}
    >
      {waiting ? `${booking.guestName}, waiting` : booking.guestName}
      {booking.rooms > 1 && ` ×${booking.rooms}`}
    </Link>
  )
}

function Cells({ days }: { days: number }) {
  return (
    <div className="grid h-10 gap-1.5" style={{ gridTemplateColumns: `repeat(${days}, minmax(0, 1fr))` }} aria-hidden="true">
      {Array.from({ length: days }, (_, index) => (
        <span key={index} className="rounded-lg bg-sunken" />
      ))}
    </div>
  )
}

/** Design "Today": each room's stays over the coming nights, booked and waiting, with free nights between. */
export function StayLedger({ rooms, stays, from, days = 14, controls }: StayLedgerProps) {
  const lanes = layoutStays(stays, from, days)
  const tonight = staysTonight(stays, from).length
  const dates = Array.from({ length: days }, (_, index) => addDays(from, index))
  return (
    <section aria-labelledby="stay-ledger" className={cx(cardStyles.base, cardStyles.variants.raised, 'p-6 pb-7')}>
      <div className="mb-5 flex flex-wrap items-baseline justify-between gap-x-6 gap-y-3">
        <div className="flex flex-wrap items-center gap-x-4 gap-y-3">
          <h2 id="stay-ledger" className="m-0 font-display text-[28px] font-bold tracking-[-0.03em]">
            The next {days} nights
          </h2>
          {controls}
        </div>
        <div className="flex flex-wrap gap-x-4.5 gap-y-2 text-meta text-ink-2" aria-hidden="true">
          <span className="flex items-center gap-1.5">
            <span className="h-3 w-4.5 rounded-[3px] bg-ink" />
            Booked
          </span>
          <span className="flex items-center gap-1.5">
            <span className="h-3 w-4.5 rounded-[3px] bg-sage-50 shadow-[inset_0_0_0_1.5px_var(--color-sage-600)]" />
            Waiting for you
          </span>
          <span className="flex items-center gap-1.5">
            <span className="h-3 w-4.5 rounded-[3px] bg-sunken" />
            Free
          </span>
        </div>
      </div>
      {rooms.length === 0 ? (
        <p className="m-0 text-sm text-ink-3">No rooms on sale here yet.</p>
      ) : (
        <div className="overflow-x-auto">
          <div className="flex min-w-[820px] flex-col gap-2">
            <div className="flex items-end gap-4 pb-1.5">
              <span className="w-[150px] shrink-0 text-meta text-ink-4">{tonight === 1 ? '1 stay tonight' : `${tonight} stays tonight`}</span>
              <div className="grid min-w-0 flex-1 gap-1.5 text-center" style={{ gridTemplateColumns: `repeat(${days}, minmax(0, 1fr))` }} aria-hidden="true">
                {dates.map((date, index) => (
                  <span key={date} className={cx('flex flex-col rounded-lg py-1 text-xs', index === 0 ? 'bg-ink font-semibold text-white' : 'text-ink-3')}>
                    <span>{weekday.format(new Date(`${date}T00:00:00Z`))}</span>
                    <span className="text-sm font-semibold">{Number(date.slice(8))}</span>
                  </span>
                ))}
              </div>
            </div>
            {rooms.map((room) => {
              const roomLanes = lanes.get(room.id) ?? []
              return (
                <div key={room.id} role="group" aria-label={room.name} className="flex items-start gap-4">
                  {/* A fixed, truncating name column keeps every row's nights under the day header. */}
                  <span className="flex h-10 w-[150px] min-w-0 shrink-0 items-center gap-2.5 text-sm font-semibold" title={room.name}>
                    {room.photoUrl ? <img src={room.photoUrl} alt="" className="size-9 shrink-0 rounded-lg object-cover" /> : null}
                    <span className="min-w-0 truncate">{room.name}</span>
                  </span>
                  <div className="flex min-w-0 flex-1 flex-col gap-1.5">
                    {(roomLanes.length ? roomLanes : [[]]).map((lane, index) => (
                      <div key={index} className="relative h-10">
                        <Cells days={days} />
                        {lane.map((bar) => (
                          <Bar key={bar.booking.ref} bar={bar} days={days} />
                        ))}
                      </div>
                    ))}
                  </div>
                </div>
              )
            })}
          </div>
        </div>
      )}
    </section>
  )
}
