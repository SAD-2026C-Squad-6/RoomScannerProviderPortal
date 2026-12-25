import { useLayoutEffect, useRef, useState, type ReactNode, type RefObject } from 'react'
import { createPortal } from 'react-dom'

import { useAnchoredPosition } from './useAnchoredPosition'

/**
 * Renders a floating layer (a menu) outside clipping containers, positioned against `anchorRef`
 * (see useAnchoredPosition). It goes into the nearest element marked data-portal-root (an open
 * dialog's panel, so it stays inside the focus trap and isn't made inert), or into document.body.
 */
export function FloatingPortal({ anchorRef, children }: { anchorRef: RefObject<HTMLElement | null>; children: ReactNode }) {
  const [target, setTarget] = useState<HTMLElement | null>(null)
  const floatingRef = useRef<HTMLDivElement>(null)
  // Measured once the layer is in the DOM, i.e. after the target is known.
  const style = useAnchoredPosition(anchorRef, floatingRef, target !== null)

  useLayoutEffect(() => {
    setTarget(anchorRef.current?.closest<HTMLElement>('[data-portal-root]') ?? document.body)
  }, [anchorRef])

  if (!target) return null
  return createPortal(
    <div ref={floatingRef} style={style} className="z-30">
      {children}
    </div>,
    target,
  )
}
