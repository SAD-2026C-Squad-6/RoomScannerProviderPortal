import type { ReactNode } from 'react'
import { Link } from 'react-router-dom'

import { Badge } from '@/ui'
import { cx } from '@/utils/cx'
import { formatStay, todayIso } from '@/utils/dates'
import { formatMoney } from '@/utils/money'

import { arrivalText, nightsText, roomText, statusDisplay } from '../../format'
import type { Booking } from '../../types'

export type BookingCardVariant = 'workflow' | 'compact'

export interface BookingCardProps {
  booking: Booking
  /** workflow: the Bookings table row. compact: one line for a room's history. */
  variant?: BookingCardVariant
  /** The page's actions (Approve, Decline); the status badge shows when there are none. */
  actions?: ReactNode
  /** Where the guest name links to, e.g. the booking's details. */
  href?: string
  selected?: boolean
}

/**
 * Grid shared by the workflow rows and their column headings. Phones get a two-column card:
 * guest and total, then the stay and the actions.
 */
export const workflowColumns =
  'grid grid-cols-[minmax(0,1fr)_auto] items-center gap-x-3 gap-y-2 md:grid-cols-[minmax(0,1.7fr)_minmax(0,1fr)_88px_minmax(190px,auto)] md:gap-y-3'

/** The default booking template: guest, booking number and room, stay, total and status. */
export function BookingCard({ booking, variant = 'workflow', actions, href, selected = false }: BookingCardProps) {
  const status = statusDisplay(booking)
  const guest = href ? (
    <Link to={href} aria-current={selected ? 'true' : undefined} className="font-semibold text-ink no-underline hover:underline">
      {booking.guestName}
    </Link>
  ) : (
    <span className="font-semibold">{booking.guestName}</span>
  )

  if (variant === 'compact')
    return (
      <div className="flex flex-wrap items-center justify-between gap-x-4 gap-y-1 px-5 py-3 text-sm">
        <span className="flex min-w-0 flex-col">
          {guest}
          <span className="text-meta text-ink-3">
            {booking.ref}, {formatStay(booking.checkIn, booking.checkOut)}, {nightsText(booking.nights)}
          </span>
        </span>
        <Badge tone={status.tone}>{status.label}</Badge>
      </div>
    )

  const arrival = booking.status === 'waiting' ? arrivalText(booking.checkIn, todayIso()) : null
  const cancelled = booking.status === 'cancelled'
  return (
    <div className={cx(workflowColumns, 'px-5 py-3 text-sm', selected && 'bg-sage-50')}>
      <span className="flex min-w-0 flex-col">
        {guest}
        <span className="truncate text-meta text-ink-3">
          {booking.ref}, {roomText(booking)}, {booking.branchName}
        </span>
      </span>
      <span className="order-3 flex flex-col items-start md:order-none">
        <span>{formatStay(booking.checkIn, booking.checkOut)}</span>
        <span className="text-meta text-ink-3">{nightsText(booking.nights)}</span>
        {arrival && <span className="mt-0.5 self-start rounded-full bg-warning-50 px-2 text-xs font-semibold whitespace-nowrap">{arrival}</span>}
      </span>
      <span className={cx('order-2 text-right font-display font-bold whitespace-nowrap tabular-nums md:order-none', cancelled && 'text-ink-3 line-through')}>
        {formatMoney(booking.total)}
        {cancelled && <span className="sr-only"> (not charged)</span>}
      </span>
      <span className="order-4 flex flex-wrap items-center justify-end gap-2 md:order-none md:justify-start">{actions ?? <Badge tone={status.tone}>{status.label}</Badge>}</span>
    </div>
  )
}
