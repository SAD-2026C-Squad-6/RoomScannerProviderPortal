import { useEffect, useRef } from 'react'

const focusable = 'input:not([type="hidden"]):not([disabled]), select:not([disabled]), textarea:not([disabled]), button:not([disabled]), [role="combobox"], [role="radio"]'

/**
 * Put focus on the first field of a panel that just opened in place (a form under "New
 * package"), so the keyboard is where the host's attention is. Returns the ref for the panel.
 */
export function useFocusFirst<T extends HTMLElement>(enabled = true) {
  const ref = useRef<T>(null)
  useEffect(() => {
    if (!enabled) return
    ref.current?.querySelector<HTMLElement>(focusable)?.focus()
  }, [enabled])
  return ref
}
