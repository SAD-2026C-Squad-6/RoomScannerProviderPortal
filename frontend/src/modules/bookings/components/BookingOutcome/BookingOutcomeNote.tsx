import { Button, StatusLine } from '@/ui'

import type { BookingOutcome, BookingWorkflow } from '../../hooks'

function outcomeText({ kind, booking }: BookingOutcome): string {
  switch (kind) {
    case 'approved':
      return `Approved ${booking.guestName}. They get a confirmation email.`
    case 'declined':
      return `Declined ${booking.guestName}’s request. They’ve been told by email and their payment is refunded.`
    case 'cancelled':
      return `Cancelled ${booking.guestName}’s booking. They’ve been told by email and their payment is refunded.`
    case 'archived':
      return `Archived ${booking.guestName}’s booking (${booking.ref}).`
    case 'restored':
      return `${booking.guestName}’s booking (${booking.ref}) is back in the lists.`
  }
}

/** The page's line about the last answer, with Undo after an archive (no toasts: context §13). */
export function BookingOutcomeNote({ workflow }: { workflow: BookingWorkflow }) {
  const { outcome } = workflow
  if (!outcome) return null
  const undo =
    outcome.kind === 'archived' ? (
      <Button variant="secondary" size="sm" loading={workflow.pending[outcome.booking.ref] === 'unarchive'} onClick={() => void workflow.unarchive(outcome.booking.ref)}>
        Undo
      </Button>
    ) : undefined
  return <StatusLine action={undo}>{outcomeText(outcome)}</StatusLine>
}
