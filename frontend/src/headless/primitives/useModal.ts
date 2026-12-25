import { useEffect, useRef, type MouseEvent, type PointerEvent, type RefObject } from 'react'

import { trapTab } from './focusable'
import { isTopModal, popModal, pushModal } from './modalStack'
import { useLatest } from './useLatest'
import { usePresence } from './usePresence'

export interface UseModalOptions {
  open: boolean
  onClose: () => void
  /** Focused on open. Otherwise an element marked data-autofocus, otherwise the panel itself. */
  initialFocus?: RefObject<HTMLElement | null>
}

/**
 * Modal behaviour for a dialog or drawer: the page behind goes inert and stops scrolling, focus
 * moves in and is trapped (Tab wraps), Escape and a click outside the panel close it, and focus
 * goes back to whatever opened it. Only the topmost modal reacts when several are open.
 */
export function useModal({ open, onClose, initialFocus }: UseModalOptions) {
  const rootRef = useRef<HTMLDivElement>(null)
  const panelRef = useRef<HTMLDivElement>(null)
  const pressedOutside = useRef(false)
  const onCloseRef = useLatest(onClose)
  const initialFocusRef = useLatest(initialFocus)
  const { mounted, closed } = usePresence(open, panelRef)

  useEffect(() => {
    const root = rootRef.current
    if (!open || !root) return undefined
    const opener = document.activeElement instanceof HTMLElement ? document.activeElement : null
    pushModal(root)

    const panel = panelRef.current
    const target = initialFocusRef.current?.current ?? panel?.querySelector<HTMLElement>('[data-autofocus]') ?? panel
    target?.focus({ preventScroll: true })

    const onKeyDown = (event: KeyboardEvent) => {
      if (!isTopModal(root)) return
      if (event.key === 'Escape' && !event.defaultPrevented) {
        event.preventDefault()
        onCloseRef.current()
      } else if (event.key === 'Tab') {
        trapTab(event, panelRef.current)
      }
    }
    document.addEventListener('keydown', onKeyDown)

    return () => {
      document.removeEventListener('keydown', onKeyDown)
      popModal(root)
      if (opener?.isConnected) opener.focus({ preventScroll: true })
    }
  }, [open, onCloseRef, initialFocusRef])

  const outside = (target: EventTarget) => !(target instanceof Node && panelRef.current?.contains(target))

  /** Spread on the element that covers the screen (backdrop and viewport included). */
  const rootProps = {
    ref: rootRef,
    onPointerDown: (event: PointerEvent) => {
      pressedOutside.current = outside(event.target)
    },
    onClick: (event: MouseEvent) => {
      const root = rootRef.current
      if (open && root && isTopModal(root) && pressedOutside.current && outside(event.target)) onCloseRef.current()
      pressedOutside.current = false
    },
  }

  return { mounted, closed, rootProps, panelRef }
}
