import { Description, Dialog, DialogPanel, DialogTitle } from '@headlessui/react'
import type { ReactNode } from 'react'

import type { ConfirmDialogState } from './hook/useConfirmDialog'

export interface ConfirmDialogClassNames {
  root?: string
  backdrop?: string
  panel?: string
  title?: string
  description?: string
  error?: string
  actions?: string
  confirm?: string
  cancel?: string
}

export interface ConfirmDialogProps {
  state: ConfirmDialogState
  title: ReactNode
  description?: ReactNode
  confirmLabel: ReactNode
  cancelLabel: ReactNode
  onConfirm: () => Promise<unknown>
  classNames?: ConfirmDialogClassNames
}

/** Asks before an action. Stays open and shows the error if the action fails. */
export function ConfirmDialog({
  state,
  title,
  description,
  confirmLabel,
  cancelLabel,
  onConfirm,
  classNames = {},
}: ConfirmDialogProps) {
  return (
    <Dialog open={state.isOpen} onClose={state.close} className={classNames.root}>
      <div aria-hidden="true" className={classNames.backdrop} />
      <DialogPanel className={classNames.panel} aria-busy={state.pending}>
        <DialogTitle className={classNames.title}>{title}</DialogTitle>
        {description && <Description className={classNames.description}>{description}</Description>}
        {state.error && (
          <p role="alert" className={classNames.error}>
            {state.error}
          </p>
        )}
        <div className={classNames.actions}>
          <button
            type="button"
            className={classNames.confirm}
            disabled={state.pending}
            onClick={() => void state.confirm(onConfirm)}
          >
            {confirmLabel}
          </button>
          <button type="button" autoFocus className={classNames.cancel} disabled={state.pending} onClick={state.close}>
            {cancelLabel}
          </button>
        </div>
      </DialogPanel>
    </Dialog>
  )
}

export interface DetailsDrawerProps {
  open: boolean
  onClose: () => void
  title: ReactNode
  children: ReactNode
  classNames?: { root?: string; backdrop?: string; panel?: string; title?: string }
}

/** Side panel with details for one selected item (a room, a booking). */
export function DetailsDrawer({ open, onClose, title, children, classNames = {} }: DetailsDrawerProps) {
  return (
    <Dialog open={open} onClose={onClose} className={classNames.root}>
      <div aria-hidden="true" className={classNames.backdrop} />
      <DialogPanel className={classNames.panel}>
        <DialogTitle className={classNames.title}>{title}</DialogTitle>
        {children}
      </DialogPanel>
    </Dialog>
  )
}
