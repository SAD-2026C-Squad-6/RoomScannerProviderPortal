import { CloseButton, Dialog as HuiDialog, DialogBackdrop, DialogPanel, DialogTitle, Description } from '@headlessui/react'
import type { ReactNode } from 'react'

import { CloseIcon } from '@/ui'
import { cx } from '@/utils/cx'

import { dialogStyles } from './Dialog.styles'
import type { DialogProps, DrawerProps } from './types'

interface HeaderProps {
  title: ReactNode
  description?: ReactNode
  closeLabel: string
}

function DialogHeader({ title, description, closeLabel }: HeaderProps) {
  return (
    <div className={dialogStyles.header}>
      <div className={dialogStyles.titles}>
        <DialogTitle className={dialogStyles.title}>{title}</DialogTitle>
        {description && <Description className={dialogStyles.description}>{description}</Description>}
      </div>
      <CloseButton className={dialogStyles.close} aria-label={closeLabel}>
        <CloseIcon size={18} />
      </CloseButton>
    </div>
  )
}

/**
 * Modal dialog: focus trap, Escape and backdrop click to close, focus returned to the opener
 * (Headless UI). Centred on desktop; a bottom sheet on phones so actions stay in thumb reach.
 */
export function Dialog({
  open,
  onClose,
  title,
  description,
  children,
  footer,
  size = 'md',
  initialFocus,
  closeLabel = 'Close',
  panelClassName,
}: DialogProps) {
  return (
    <HuiDialog open={open} onClose={onClose} className={dialogStyles.root} initialFocus={initialFocus}>
      <DialogBackdrop transition className={dialogStyles.backdrop} />
      <div className={dialogStyles.viewport}>
        <DialogPanel transition className={cx(dialogStyles.panel, dialogStyles.sizes[size], panelClassName)}>
          <DialogHeader title={title} description={description} closeLabel={closeLabel} />
          {children && <div className={dialogStyles.body}>{children}</div>}
          {footer && <div className={dialogStyles.footer}>{footer}</div>}
        </DialogPanel>
      </div>
    </HuiDialog>
  )
}

/** Side panel for details (a booking, a room) next to the list it came from. */
export function Drawer({ open, onClose, title, description, children, footer, initialFocus, closeLabel = 'Close', panelClassName }: DrawerProps) {
  return (
    <HuiDialog open={open} onClose={onClose} className={dialogStyles.root} initialFocus={initialFocus}>
      <DialogBackdrop transition className={dialogStyles.backdrop} />
      <div className={dialogStyles.drawerViewport}>
        <DialogPanel transition className={cx(dialogStyles.drawerPanel, panelClassName)}>
          <DialogHeader title={title} description={description} closeLabel={closeLabel} />
          {children && <div className={dialogStyles.body}>{children}</div>}
          {footer && <div className={dialogStyles.footer}>{footer}</div>}
        </DialogPanel>
      </div>
    </HuiDialog>
  )
}
