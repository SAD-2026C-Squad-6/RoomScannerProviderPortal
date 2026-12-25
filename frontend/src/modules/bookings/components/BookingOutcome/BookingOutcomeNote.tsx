import { useEffect, useRef } from 'react'

import { Button, StatusLine } from '@/ui'

import type { BookingOutcome, BookingWorkflow } from '../../hooks'

function outcomeText({ kind, booking }: BookingOutcome): string {
  switch (kind) {
    case 'approved':
      return `Approved ${booking.guestName}. They get a confirmation email.`
    case 'approval-pending':
      return `Approval sent for ${booking.guestName}. It’s still being confirmed; the booking updates once it is.`
    case 'declined':
      return `Declined ${booking.guestName}’s request. They’ve been told by email and their refund has started.`
    case 'cancelled':
      return `Cancelled ${booking.guestName}’s booking. They’ve been told by email and their refund has started.`
    case 'archived':
      return `Archived ${booking.guestName}’s booking (${booking.ref}).`
    case 'restored':
      return `${booking.guestName}’s booking (${booking.ref}) is back in the lists.`
  }
}

export interface BookingOutcomeNoteProps {
  workflow: BookingWorkflow
  /** A booking whose problems are shown beside it already (the open panel). */
  exceptRef?: string
}

/**
 * The page's line about the last answer, with Undo after an archive (no toasts: context §13), and
 * the last problem. Always in the DOM so it is announced. The answered row often leaves the list,
 * so the note takes focus rather than letting it drop to the page.
 */
export function BookingOutcomeNote({ workflow, exceptRef }: BookingOutcomeNoteProps) {
  const { outcome } = workflow
  const problem = workflow.problem && workflow.problem.ref !== exceptRef ? workflow.problem : null
  const box = useRef<HTMLDivElement>(null)

  useEffect(() => {
    if (outcome) box.current?.focus()
  }, [outcome])
  useEffect(() => {
    const lost = !document.activeElement || document.activeElement === document.body
    if (problem && lost) box.current?.focus()
  }, [problem])

  const undo =
    outcome?.kind === 'archived' ? (
      <Button variant="secondary" size="sm" loading={workflow.pending[outcome.booking.ref] === 'unarchive'} onClick={() => void workflow.unarchive(outcome.booking.ref)}>
        Undo
      </Button>
    ) : undefined
  return (
    <div ref={box} tabIndex={-1} className="flex flex-col gap-1 rounded-sm outline-none focus-visible:outline-2 focus-visible:outline-solid focus-visible:outline-offset-4 focus-visible:outline-ink">
      <StatusLine action={undo} className={outcome ? undefined : 'sr-only'}>
        {outcome ? outcomeText(outcome) : null}
      </StatusLine>
      {problem && <StatusLine tone="error">{problem.message}</StatusLine>}
    </div>
  )
}
