const FOCUSABLE =
  'a[href], area[href], button:not([disabled]), input:not([disabled]):not([type="hidden"]), select:not([disabled]), ' +
  'textarea:not([disabled]), iframe, summary, [tabindex], [contenteditable="true"]'

/** Elements a Tab press can reach inside `root`, in document order. */
export function focusableWithin(root: ParentNode = document): HTMLElement[] {
  return Array.from(root.querySelectorAll<HTMLElement>(FOCUSABLE)).filter(
    (element) => element.tabIndex >= 0 && !element.closest('[inert], [hidden], [aria-hidden="true"]'),
  )
}

/** Moves focus to the element a Tab (dir 1) or Shift+Tab (dir -1) from `from` would reach. */
export function focusFrom(from: HTMLElement | null, dir: 1 | -1) {
  if (!from) return
  const all = focusableWithin(document)
  const index = all.indexOf(from)
  const target = index === -1 ? undefined : all[index + dir]
  ;(target ?? from).focus()
}

/** Keeps Tab and Shift+Tab inside `container` (modal focus trap). */
export function trapTab(event: KeyboardEvent, container: HTMLElement | null) {
  if (!container) return
  const items = focusableWithin(container)
  const first = items[0]
  const last = items[items.length - 1]
  const active = document.activeElement as HTMLElement | null
  if (!first || !last) {
    event.preventDefault()
    container.focus()
    return
  }
  const inside = active !== null && container.contains(active)
  if (event.shiftKey && (!inside || active === first || active === container)) {
    event.preventDefault()
    last.focus()
  } else if (!event.shiftKey && (!inside || active === last)) {
    event.preventDefault()
    first.focus()
  }
}
