import { useRef } from 'react'

import { Dialog } from '../Dialog'
import { Button } from '@/ui'

import { confirmStyles } from './Confirm.styles'
import type { ConfirmDialogProps } from './types'

/**
 * The same confirmation as a modal, for actions started away from the item they change.
 * Escape, the backdrop and the close button cancel; only the red button acts.
 */
export function ConfirmDialog<T>({ state, title, message, confirmLabel, cancelLabel = 'Keep it', pendingLabel, error, children }: ConfirmDialogProps<T>) {
  const cancelRef = useRef<HTMLButtonElement>(null)

  return (
    <Dialog
      open={state.isAsking}
      onClose={state.cancel}
      title={title}
      description={message}
      size="sm"
      initialFocus={cancelRef}
      footer={
        <>
          <Button variant="danger" loading={state.isPending} loadingText={pendingLabel} onClick={() => void state.confirm()}>
            {confirmLabel}
          </Button>
          <Button ref={cancelRef} variant="secondary" disabled={state.isPending} onClick={state.cancel}>
            {cancelLabel}
          </Button>
        </>
      }
    >
      {children}
      {error && (
        <p role="alert" className={confirmStyles.error}>
          {error}
        </p>
      )}
    </Dialog>
  )
}
