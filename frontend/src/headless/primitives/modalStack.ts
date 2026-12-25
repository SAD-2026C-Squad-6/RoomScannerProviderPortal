/**
 * Open modals, newest last. Only the top one reacts to Escape and outside clicks; everything else
 * on the page is made inert (no focus, no clicks, hidden from screen readers) and the page stops
 * scrolling until the last modal closes.
 */
const stack: HTMLElement[] = []
const madeInert = new Set<Element>()
let savedOverflow: string | null = null

function sync() {
  for (const element of madeInert) element.removeAttribute('inert')
  madeInert.clear()

  const top = stack[stack.length - 1]
  if (top) {
    for (const child of Array.from(document.body.children)) {
      if (child === top || child.contains(top) || child.hasAttribute('inert')) continue
      child.setAttribute('inert', '')
      madeInert.add(child)
    }
  }

  const root = document.documentElement
  if (top && savedOverflow === null) {
    savedOverflow = root.style.overflow
    root.style.overflow = 'hidden'
  } else if (!top && savedOverflow !== null) {
    root.style.overflow = savedOverflow
    savedOverflow = null
  }
}

export function pushModal(element: HTMLElement) {
  stack.push(element)
  sync()
}

export function popModal(element: HTMLElement) {
  const index = stack.lastIndexOf(element)
  if (index !== -1) stack.splice(index, 1)
  sync()
}

export function isTopModal(element: HTMLElement) {
  return stack[stack.length - 1] === element
}
