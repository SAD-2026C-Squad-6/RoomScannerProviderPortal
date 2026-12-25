import { useCallback, useRef } from 'react'

/**
 * Remember what had focus when a panel opened, and go back to it when the panel closes: closing
 * a form must not leave the keyboard at the top of the page.
 */
export function useReturnFocus() {
  const opener = useRef<HTMLElement | null>(null)
  const remember = useCallback(() => {
    opener.current = document.activeElement instanceof HTMLElement && document.activeElement !== document.body ? document.activeElement : null
  }, [])
  const restore = useCallback(() => {
    const target = opener.current
    opener.current = null
    // After the render that closes the panel, so a trigger that comes back is there to focus.
    requestAnimationFrame(() => {
      if (target?.isConnected) target.focus()
    })
  }, [])
  return { remember, restore }
}
