import { useLayoutEffect, useState, type CSSProperties, type RefObject } from 'react'

const EDGE = 8

/**
 * Fixed-position coordinates that put a floating element above the anchor, lined up with its start
 * edge ("top start"), flipping below when there is no room above and staying inside the viewport.
 * Follows scrolling and resizing while open.
 */
export function useAnchoredPosition(anchorRef: RefObject<HTMLElement | null>, floatingRef: RefObject<HTMLElement | null>, open: boolean, gap = 6) {
  // Transparent (not visibility: hidden) until measured, so the layer can already take focus.
  // Transparent (not visibility: hidden) until measured, so the layer can already take focus.
  const [style, setStyle] = useState<CSSProperties>({ position: 'fixed', top: 0, left: 0, opacity: 0, pointerEvents: 'none' })

  useLayoutEffect(() => {
    if (!open) return undefined
    const update = () => {
      const anchor = anchorRef.current?.getBoundingClientRect()
      const floating = floatingRef.current?.getBoundingClientRect()
      if (!anchor || !floating) return
      let top = anchor.top - gap - floating.height
      if (top < EDGE) top = anchor.bottom + gap
      const left = Math.max(EDGE, Math.min(anchor.left, window.innerWidth - floating.width - EDGE))
      setStyle({ position: 'fixed', top, left })
    }
    update()
    window.addEventListener('scroll', update, true)
    window.addEventListener('resize', update)
    return () => {
      window.removeEventListener('scroll', update, true)
      window.removeEventListener('resize', update)
    }
  }, [open, anchorRef, floatingRef, gap])

  return style
}
