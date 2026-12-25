import { useCallback, useRef, useState } from 'react'

import { FormRejection, toUserError } from '@/shared/errors'
import { invalidateQueries } from '@/shared/hooks'

import { BookingConflict } from '../errors'
import { bookingService } from '../services'
import type { BookingDetails } from '../types'
import { bookingsKeys } from './keys'

export type BookingAction = 'approve' | 'cancel' | 'archive' | 'unarchive'

/** What just happened, for the page's status line (and Undo after an archive). */
export interface BookingOutcome {
  /** approval-pending: Booking accepted the approval but hadn't confirmed it when we stopped asking. */
  kind: 'approved' | 'approval-pending' | 'declined' | 'cancelled' | 'archived' | 'restored'
  booking: BookingDetails
}

export interface BookingProblem {
  ref: string
  action: BookingAction
  message: string
}

function conflictMessage(conflict: BookingConflict): string {
  const current = conflict.current
  if (current?.status === 'cancelled' && current.cancelledBy === 'guest') return `${current.guestName} cancelled this booking before your answer reached us.`
  if (current?.status === 'confirmed') return 'This request was already approved.'
  if (current?.status === 'cancelled') return 'This booking was already cancelled.'
  return 'This booking changed before your answer reached us. It now shows its latest state.'
}

function problemMessage(error: unknown): string {
  if (error instanceof BookingConflict) return conflictMessage(error)
  if (error instanceof FormRejection) return error.fields.reason ?? error.formMessage ?? 'Check the reason and try again.'
  const userError = toUserError(error, { subject: 'booking' })
  return [userError.title, userError.message].filter(Boolean).join(' ')
}

/**
 * The front desk's answers (PP-MONEY-S01, PP-ROOM-M02): approve, decline or cancel, archive and
 * put back. Each booking runs one action at a time; every change refreshes the lists and counts.
 */
export function useBookingWorkflow() {
  const [pending, setPending] = useState<Record<string, BookingAction>>({})
  const [outcome, setOutcome] = useState<BookingOutcome | null>(null)
  const [problem, setProblem] = useState<BookingProblem | null>(null)
  const inFlight = useRef(new Set<string>())

  const run = useCallback(async (ref: string, action: BookingAction, call: () => Promise<BookingDetails>, kind: (booking: BookingDetails) => BookingOutcome['kind']) => {
    if (inFlight.current.has(ref)) return false
    inFlight.current.add(ref)
    setPending((current) => ({ ...current, [ref]: action }))
    setProblem(null)
    try {
      const booking = await call()
      setOutcome({ kind: kind(booking), booking })
      return true
    } catch (error) {
      setProblem({ ref, action, message: problemMessage(error) })
      return false
    } finally {
      inFlight.current.delete(ref)
      setPending(({ [ref]: _done, ...rest }) => rest)
      invalidateQueries(bookingsKeys.all)
    }
  }, [])

  return {
    pending,
    outcome,
    problem,
    approve: useCallback(
      (ref: string) => run(ref, 'approve', () => bookingService.approve(ref), (booking) => (booking.status === 'waiting' ? 'approval-pending' : 'approved')),
      [run],
    ),
    /** Declines a waiting request, or cancels a confirmed stay before it starts. */
    cancel: useCallback(
      (booking: { ref: string; status: BookingDetails['status'] }, reason?: string) =>
        run(booking.ref, 'cancel', () => bookingService.cancel(booking.ref, reason), () => (booking.status === 'waiting' ? 'declined' : 'cancelled')),
      [run],
    ),
    archive: useCallback((ref: string) => run(ref, 'archive', () => bookingService.archive(ref), () => 'archived'), [run]),
    unarchive: useCallback((ref: string) => run(ref, 'unarchive', () => bookingService.unarchive(ref), () => 'restored'), [run]),
    dismiss: useCallback(() => {
      setOutcome(null)
      setProblem(null)
    }, []),
  }
}

export type BookingWorkflow = ReturnType<typeof useBookingWorkflow>
