import type { ReactNode, RefObject } from 'react'

export interface DialogState<T> {
  isOpen: boolean
  /** What the dialog is about, e.g. the booking being shown. */
  payload: T | null
  open: (payload?: T) => void
  close: () => void
}

interface DialogBaseProps {
  open: boolean
  onClose: () => void
  /** Visible heading; also the dialog's accessible name. */
  title: ReactNode
  description?: ReactNode
  children?: ReactNode
  /** Actions pinned under the content. */
  footer?: ReactNode
  /** Element to focus on open; the first focusable element when left out. */
  initialFocus?: RefObject<HTMLElement | null>
  /** Label of the corner close button (hidden visually, read by screen readers). */
  closeLabel?: string
  /** Extra classes for the panel, for page-specific presentation. */
  panelClassName?: string
}

/** Centred modal on desktop, bottom sheet on phones. */
export interface DialogProps extends DialogBaseProps {
  size?: 'sm' | 'md' | 'lg'
}

/** Side panel from the right on desktop, full screen on phones. */
export type DrawerProps = DialogBaseProps
