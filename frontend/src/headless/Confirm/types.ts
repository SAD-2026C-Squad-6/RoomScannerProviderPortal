import type { ReactNode } from 'react'

export type ConfirmStatus = 'idle' | 'asking' | 'pending'

export interface UseConfirmOptions<T> {
  /** Runs the destructive action. Throw (or reject) to keep the question open with the error. */
  onConfirm: (payload: T) => Promise<unknown> | unknown
}

export interface ConfirmState<T> {
  status: ConfirmStatus
  /** What is being confirmed, e.g. the room to archive. */
  payload: T | null
  /** What onConfirm threw on the last attempt; cleared on the next ask or confirm. */
  error: unknown
  isAsking: boolean
  isPending: boolean
  /** Opens the question. Remembers the focused element to return focus on cancel. */
  ask: (payload?: T) => void
  /** Closes the question without acting. Ignored while the action runs. */
  cancel: () => void
  /** Runs onConfirm with the payload. Only the confirm button calls it: dismissing never acts. */
  confirm: () => Promise<void>
}

export interface ConfirmPresentationProps<T> {
  state: ConfirmState<T>
  /** Bold question: "Archive Attic Single?" */
  title: ReactNode
  /** What happens next: "Guests will no longer see it or be able to book it." */
  message?: ReactNode
  confirmLabel: ReactNode
  cancelLabel?: ReactNode
  /** Label while the action runs, e.g. "Archiving…". */
  pendingLabel?: ReactNode
  /** Message for state.error, mapped by the caller's hook. */
  error?: ReactNode
  /** Extra inputs, e.g. an optional reason for the guest. */
  children?: ReactNode
}

export interface InlineConfirmProps<T> extends ConfirmPresentationProps<T> {
  /** row: question and buttons on one line (cards). stack: buttons under the question (panels). */
  layout?: 'row' | 'stack'
  className?: string
}

export type ConfirmDialogProps<T> = ConfirmPresentationProps<T>
