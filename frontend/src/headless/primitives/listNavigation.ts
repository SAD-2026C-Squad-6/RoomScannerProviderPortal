import { useRef } from 'react'

export interface NavigableItem {
  disabled?: boolean
}

export function firstEnabled(items: readonly NavigableItem[]): number {
  return items.findIndex((item) => !item.disabled)
}

export function lastEnabled(items: readonly NavigableItem[]): number {
  for (let index = items.length - 1; index >= 0; index -= 1) if (!items[index]?.disabled) return index
  return -1
}

/**
 * The next enabled index from `from` in direction `dir`. From -1 it starts at the first (or last)
 * enabled item. Without `wrap` it stays on the edge; with it, it goes round.
 */
export function stepEnabled(items: readonly NavigableItem[], from: number, dir: 1 | -1, wrap = false): number {
  if (from < 0 || from >= items.length) return dir === 1 ? firstEnabled(items) : lastEnabled(items)
  for (let offset = 1; offset <= items.length; offset += 1) {
    let index = from + dir * offset
    if (wrap) index = (index + items.length) % items.length
    else if (index < 0 || index >= items.length) return from
    if (!items[index]?.disabled) return index
  }
  return from
}

/** True for a key press that types a character (for type-ahead), not a shortcut. */
export function isTypeaheadKey(event: { key: string; ctrlKey: boolean; metaKey: boolean; altKey: boolean }) {
  return event.key.length === 1 && !event.ctrlKey && !event.metaKey && !event.altKey
}

/**
 * Type-ahead for lists: letters typed within 350 ms build a prefix, and the next enabled item whose
 * label starts with it (after the current one, wrapping) is returned, or -1.
 */
export function useTypeahead() {
  const buffer = useRef('')
  const timer = useRef<ReturnType<typeof setTimeout> | undefined>(undefined)

  return (key: string, labels: readonly string[], items: readonly NavigableItem[], from: number): number => {
    clearTimeout(timer.current)
    buffer.current += key.toLowerCase()
    timer.current = setTimeout(() => {
      buffer.current = ''
    }, 350)
    const prefix = buffer.current
    const start = prefix.length === 1 ? from + 1 : Math.max(from, 0)
    for (let offset = 0; offset < labels.length; offset += 1) {
      const index = (start + offset) % labels.length
      if (!items[index]?.disabled && labels[index]?.toLowerCase().startsWith(prefix)) return index
    }
    return -1
  }
}
