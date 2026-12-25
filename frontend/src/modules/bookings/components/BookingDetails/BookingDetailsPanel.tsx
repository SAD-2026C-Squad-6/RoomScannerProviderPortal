import { useEffect, useState } from 'react'

import { InlineConfirm, useConfirm } from '@/headless'
import { Badge, Button, cardStyles, StatusLine, TextAreaField } from '@/ui'
import { cx } from '@/utils/cx'
import { daysBetween, formatDate, formatDay, todayIso } from '@/utils/dates'
import { formatMoney } from '@/utils/money'

import type { BookingWorkflow } from '../../hooks'
import { arrivalText, guestsText, nightsText, statusDisplay } from '../../format'
import type { BookingDetails, PaymentState } from '../../types'

export interface BookingDetailsPanelProps {
  booking: BookingDetails
  workflow: BookingWorkflow
  /** Open the decline question at once (the list row's Decline button). */
  startDeclining?: boolean
  className?: string
}

const REASON_LIMIT = 500

const paymentText: Record<PaymentState, string> = {
  held: 'The guest’s payment is held until you answer.',
  released: 'The guest’s payment has been released to you.',
  'refund-pending': 'The guest’s payment is being refunded.',
  refunded: 'The guest’s payment has been refunded.',
  'refund-failed': 'The refund to the guest didn’t go through.',
}

function statusText(booking: BookingDetails, today: string): string {
  switch (booking.status) {
    case 'waiting':
      return 'This request stays open until you approve or decline it.'
    case 'confirmed':
      return daysBetween(today, booking.checkIn) > 0 ? 'Confirmed. The guest has their confirmation email.' : 'Confirmed. The guest’s stay has started.'
    case 'completed':
      return 'Stay completed.'
    case 'cancelled':
      if (booking.cancelledBy === 'guest') return 'The guest cancelled this booking.'
      return `You cancelled this booking.${booking.cancelReason ? ` Reason sent: “${booking.cancelReason}”` : ''}`
  }
}

/**
 * One booking in full (design "Bookings" side panel): stay, guests, price with any Premium
 * discount, the payment held for it, and the host's answer (PP-MONEY-S01). Declining or cancelling
 * asks first, with an optional reason for the guest; dismissing never cancels.
 */
export function BookingDetailsPanel({ booking, workflow, startDeclining = false, className }: BookingDetailsPanelProps) {
  const today = todayIso()
  const [reason, setReason] = useState('')
  const busy = workflow.pending[booking.ref]
  const problem = workflow.problem?.ref === booking.ref ? workflow.problem : null
  const waiting = booking.status === 'waiting'
  const cancellable = waiting || (booking.status === 'confirmed' && daysBetween(today, booking.checkIn) > 0)
  const archivable = (booking.status === 'completed' || booking.status === 'cancelled') && !booking.archived

  const cancelConfirm = useConfirm({
    onConfirm: async () => {
      if (!(await workflow.cancel(booking, reason))) throw new Error('not cancelled')
      setReason('')
    },
  })
  const { ask } = cancelConfirm
  useEffect(() => {
    if (startDeclining && waiting) ask()
  }, [startDeclining, waiting, ask])
  const status = statusDisplay(booking)
  const arrival = waiting ? arrivalText(booking.checkIn, today) : null
  const asking = cancelConfirm.isAsking

  return (
    <aside aria-labelledby="booking-guest" className={cx(cardStyles.base, cardStyles.variants.raised, 'flex flex-col gap-5 p-6', className)}>
      <div className="flex flex-col gap-1">
        <span className="text-meta text-ink-4">
          {booking.ref}, requested {formatDate(booking.receivedAt)}
        </span>
        <h2 id="booking-guest" className="m-0 font-display text-[34px] leading-none font-extrabold tracking-[-0.035em]">
          {booking.guestName}
        </h2>
        <span className="text-[15px]">
          {booking.roomName}, {booking.branchName}
        </span>
        <span className="mt-1 flex flex-wrap gap-2">
          <Badge tone={status.tone}>{status.label}</Badge>
          {booking.archived && <Badge tone="outline">Archived</Badge>}
        </span>
      </div>

      <dl className="m-0 grid grid-cols-2 gap-x-4 gap-y-3 text-sm">
        <div>
          <dt className="text-meta text-ink-4">Check-in</dt>
          <dd className="m-0 font-semibold">{formatDay(booking.checkIn)}</dd>
        </div>
        <div>
          <dt className="text-meta text-ink-4">Check-out</dt>
          <dd className="m-0 font-semibold">{formatDay(booking.checkOut)}</dd>
        </div>
        <div className="col-span-2">
          <dt className="text-meta text-ink-4">Guests</dt>
          <dd className="m-0 font-semibold">
            {guestsText(booking)}
            {booking.rooms > 1 && <span className="font-normal text-ink-3"> in {booking.rooms} rooms</span>}
          </dd>
        </div>
      </dl>

      <div className="flex flex-col gap-2 rounded-panel bg-sunken p-4 text-sm" aria-label="Price">
        <div className="flex justify-between gap-4">
          <span>
            {nightsText(booking.nights)} × {formatMoney(booking.nightlyRate)}
            {booking.rooms > 1 && ` × ${booking.rooms} rooms`}
          </span>
          <span className="whitespace-nowrap tabular-nums">{formatMoney(booking.subtotal)}</span>
        </div>
        {booking.discount && (
          <div className="flex justify-between gap-4 text-sage-800">
            <span>{booking.discount.name}, Premium member</span>
            <span className="whitespace-nowrap tabular-nums">−{formatMoney(booking.discount.amount)}</span>
          </div>
        )}
        <div className="flex justify-between gap-4 border-t border-dashed border-line pt-2">
          <strong>Total</strong>
          <strong className="font-display whitespace-nowrap tabular-nums">{formatMoney(booking.total)}</strong>
        </div>
        <p className={cx('m-0 text-meta', booking.payment.state === 'refund-failed' ? 'text-danger' : 'text-ink-3')}>
          {paymentText[booking.payment.state]}
          {booking.payment.state === 'refund-failed' && booking.payment.failureReason && ` ${booking.payment.failureReason}`}
        </p>
      </div>

      <p className={cx('m-0 rounded-panel px-4 py-3 text-sm', arrival ? 'bg-warning-50' : 'bg-sunken')}>
        {statusText(booking, today)}
        {arrival && <strong> The guest {arrival.charAt(0).toLowerCase() + arrival.slice(1)}.</strong>}
      </p>

      {waiting && !asking && (
        <div className="flex gap-2.5">
          <Button className="flex-1" size="lg" loading={busy === 'approve'} loadingText="Approving…" disabled={Boolean(busy)} onClick={() => void workflow.approve(booking.ref)}>
            Approve
          </Button>
          <Button className="flex-1" size="lg" variant="secondary" disabled={Boolean(busy)} onClick={() => cancelConfirm.ask()}>
            Decline
          </Button>
        </div>
      )}
      {!waiting && cancellable && !asking && (
        <Button variant="secondary" disabled={Boolean(busy)} onClick={() => cancelConfirm.ask()}>
          Cancel booking
        </Button>
      )}
      {cancellable && (
        <InlineConfirm
          state={cancelConfirm}
          layout="stack"
          title={waiting ? `Decline ${booking.guestName}’s request?` : `Cancel ${booking.guestName}’s booking?`}
          message="The nights open up again, the guest is told by email and their payment is refunded."
          confirmLabel={waiting ? 'Decline request' : 'Cancel booking'}
          pendingLabel={waiting ? 'Declining…' : 'Cancelling…'}
          error={cancelConfirm.error ? problem?.message : undefined}
        >
          <TextAreaField
            label="Reason for the guest (optional)"
            rows={2}
            maxLength={REASON_LIMIT}
            value={reason}
            onChange={(event) => setReason(event.target.value)}
            placeholder="The room is closed for repairs on these dates."
          />
        </InlineConfirm>
      )}

      {archivable && (
        <div className="flex flex-col gap-1.5">
          <Button variant="secondary" loading={busy === 'archive'} loadingText="Archiving…" disabled={Boolean(busy)} onClick={() => void workflow.archive(booking.ref)}>
            Archive
          </Button>
          <span className="text-meta text-ink-3">Moves it out of these lists. Its status and nights stay as they are.</span>
        </div>
      )}
      {booking.archived && (
        <Button variant="secondary" loading={busy === 'unarchive'} loadingText="Putting back…" disabled={Boolean(busy)} onClick={() => void workflow.unarchive(booking.ref)}>
          Put back in the lists
        </Button>
      )}

      {problem && !asking && <StatusLine tone="error">{problem.message}</StatusLine>}
    </aside>
  )
}
