import { Link } from 'react-router-dom'

import { paths } from '@/config/routes'
import { Button, cardStyles } from '@/ui'
import { cx } from '@/utils/cx'
import { formatStay, todayIso } from '@/utils/dates'
import { formatMoney } from '@/utils/money'

import type { BookingWorkflow } from '../../hooks'
import { arrivalText, roomText } from '../../format'
import type { Booking } from '../../types'
import { BookingList, type BookingListSource } from '../BookingList'
import { BookingOutcomeNote } from '../BookingOutcome'

export interface WaitingRequestsProps {
  list: BookingListSource
  workflow: BookingWorkflow
  /** All requests waiting, when known, for "See all N". */
  total?: number
  /** How many to show here; the rest are on the Bookings page. */
  max?: number
}

function RequestRow({ booking, workflow }: { booking: Booking; workflow: BookingWorkflow }) {
  const busy = workflow.pending[booking.ref]
  const arrival = arrivalText(booking.checkIn, todayIso())
  const problem = workflow.problem?.ref === booking.ref ? workflow.problem.message : null
  return (
    <div className="flex flex-col gap-2 px-5 py-3.5">
      <div className="flex items-center gap-3">
        <div className="flex min-w-0 flex-1 flex-col">
          <Link to={paths.booking(booking.ref)} className="text-[15px] font-semibold text-ink no-underline hover:underline">
            {booking.guestName}
          </Link>
          <span className="text-meta text-ink-4">
            {roomText(booking)}, {booking.branchName}, {formatStay(booking.checkIn, booking.checkOut)}
          </span>
          {arrival && <span className="mt-1 self-start rounded-full bg-warning-50 px-2 text-xs font-semibold">{arrival}</span>}
        </div>
        <span className="font-display text-base font-bold tabular-nums">{formatMoney(booking.total)}</span>
        <Button aria-label={`Approve ${booking.guestName}`} loading={busy === 'approve'} loadingText="Approving…" disabled={Boolean(busy)} onClick={() => void workflow.approve(booking.ref)}>
          Approve
        </Button>
      </div>
      {problem && (
        <p role="alert" className="m-0 text-sm text-danger">
          {problem}
        </p>
      )}
    </div>
  )
}

/** Today's "Waiting for your answer": the newest requests, approved in place (PP-MONEY-S01). */
export function WaitingRequests({ list, workflow, total, max = 5 }: WaitingRequestsProps) {
  const shown = { ...list, items: list.items.slice(0, max) }
  const more = (total ?? list.items.length) > max
  return (
    <section aria-labelledby="waiting-requests" className={cx(cardStyles.base, cardStyles.variants.raised, 'overflow-hidden')}>
      <h2 id="waiting-requests" className="m-0 border-b-[1.5px] border-ink px-5 py-4 font-display text-[17px] font-bold">
        Waiting for your answer
      </h2>
      <BookingList
        list={shown}
        variant="compact"
        paged={false}
        label="Waiting for your answer"
        renderItem={(booking) => <RequestRow booking={booking} workflow={workflow} />}
        empty={<p className="m-0 p-5 text-[15px]">Nothing is waiting. New requests show up here.</p>}
      />
      <div className="flex flex-col gap-3 border-t border-dashed border-line px-5 py-4">
        <BookingOutcomeNote workflow={workflow} />
        <Link to={paths.bookings} className="text-sm font-semibold">
          {more && total ? `See all ${total} requests` : 'See each request in full'}
        </Link>
      </div>
    </section>
  )
}
