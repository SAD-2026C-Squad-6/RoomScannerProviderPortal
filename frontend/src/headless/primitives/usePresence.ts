import { useEffect, useState, type RefObject } from 'react'

/** Longest transition (duration + delay) set on the element, in ms. 0 when it has none. */
function transitionMs(element: Element): number {
  const style = getComputedStyle(element)
  const seconds = (value: string) => value.split(',').map((part) => Number.parseFloat(part) || 0)
  const durations = seconds(style.transitionDuration || '0s')
  const delays = seconds(style.transitionDelay || '0s')
  const longest = Math.max(0, ...durations.map((duration, index) => duration + (delays[index] ?? delays[0] ?? 0)))
  return Math.round(longest * 1000)
}

/**
 * Keeps an element mounted while it animates out. `closed` drives the `data-closed` attribute the
 * styles transition from and to: true until the first frame after opening, and from the moment it
 * starts closing until it unmounts. Without a CSS transition (tests, reduced motion) it unmounts on
 * the next tick.
 */
export function usePresence(open: boolean, elementRef: RefObject<HTMLElement | null>) {
  // True from the frame after opening until the closing transition has finished.
  const [shown, setShown] = useState(false)

  useEffect(() => {
    if (open) {
      const frame = requestAnimationFrame(() => setShown(true))
      return () => cancelAnimationFrame(frame)
    }
    const ms = elementRef.current ? transitionMs(elementRef.current) : 0
    const timer = setTimeout(() => setShown(false), ms)
    return () => clearTimeout(timer)
  }, [open, elementRef])

  return { mounted: open || shown, closed: !open || !shown }
}
