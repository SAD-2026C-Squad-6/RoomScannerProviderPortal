import { useId } from 'react'
import { createPortal } from 'react-dom'

import { CloseIcon } from '@/ui'
import { cx } from '@/utils/cx'

import { useModal } from '../primitives'
import { dialogStyles } from './Dialog.styles'
import type { DialogProps, DrawerProps } from './types'

interface ModalFrameProps extends Omit<DrawerProps, 'panelClassName'> {
  viewportClassName: string
  panelClassName: string
}

/**
 * Shared frame for Dialog and Drawer: a portal with a backdrop and a labelled role="dialog" panel.
 * Behaviour (inert page, focus trap, Escape, outside click, focus return) comes from useModal.
 */
function ModalFrame({ open, onClose, title, description, children, footer, initialFocus, closeLabel = 'Close', viewportClassName, panelClassName }: ModalFrameProps) {
  const titleId = useId()
  const descriptionId = useId()
  const { mounted, closed, rootProps, panelRef } = useModal({ open, onClose, initialFocus })
  if (!mounted) return null
  const state = closed ? '' : undefined

  return createPortal(
    <div {...rootProps} className={dialogStyles.root}>
      <div className={dialogStyles.backdrop} data-closed={state} aria-hidden="true" />
      <div className={viewportClassName}>
        <div
          ref={panelRef}
          role="dialog"
          aria-modal="true"
          aria-labelledby={titleId}
          aria-describedby={description ? descriptionId : undefined}
          tabIndex={-1}
          data-portal-root=""
          data-closed={state}
          className={panelClassName}
        >
          <div className={dialogStyles.header}>
            <div className={dialogStyles.titles}>
              <h2 id={titleId} className={dialogStyles.title}>
                {title}
              </h2>
              {description && (
                <p id={descriptionId} className={dialogStyles.description}>
                  {description}
                </p>
              )}
            </div>
            <button type="button" className={dialogStyles.close} aria-label={closeLabel} onClick={onClose}>
              <CloseIcon size={18} />
            </button>
          </div>
          {children && <div className={dialogStyles.body}>{children}</div>}
          {footer && <div className={dialogStyles.footer}>{footer}</div>}
        </div>
      </div>
    </div>,
    document.body,
  )
}

/**
 * Modal dialog: the page behind is inert, focus is trapped inside, Escape and a click outside
 * close it, and focus goes back to the opener. Centred on desktop; a bottom sheet on phones so
 * actions stay in thumb reach.
 */
export function Dialog({ size = 'md', panelClassName, ...props }: DialogProps) {
  return <ModalFrame {...props} viewportClassName={dialogStyles.viewport} panelClassName={cx(dialogStyles.panel, dialogStyles.sizes[size], panelClassName)} />
}

/** Side panel for details (a booking, a room) next to the list it came from. */
export function Drawer({ panelClassName, ...props }: DrawerProps) {
  return <ModalFrame {...props} viewportClassName={dialogStyles.drawerViewport} panelClassName={cx(dialogStyles.drawerPanel, panelClassName)} />
}
