import { useCallback, useId, useRef, useState, type FocusEvent, type KeyboardEvent } from 'react'

import { focusFrom } from './focusable'
import { firstEnabled, isTypeaheadKey, lastEnabled, stepEnabled, useTypeahead, type NavigableItem } from './listNavigation'

export interface UseMenuOptions {
  items: readonly (NavigableItem & { label: string })[]
  /** Runs the chosen item. The menu closes and focus goes back to its button first. */
  onAction: (index: number) => void
}

/**
 * A button that opens a menu of actions (WAI-ARIA menu button pattern). The menu takes focus:
 * arrows, Home/End and type-ahead move; Enter, Space or a click runs an item; Escape closes; Tab
 * closes and moves on. Render the menu in a FloatingPortal to place it above the button.
 */
export function useMenu({ items, onAction }: UseMenuOptions) {
  const baseId = useId()
  const ids = { button: `${baseId}button`, menu: `${baseId}menu` }
  const itemId = (index: number) => `${baseId}item-${index}`
  const buttonRef = useRef<HTMLButtonElement>(null)
  const [open, setOpen] = useState(false)
  const [active, setActive] = useState(-1)
  const typeahead = useTypeahead()

  const openAt = (index: number) => {
    setActive(index)
    setOpen(true)
  }

  const close = (focusButton = true) => {
    setOpen(false)
    setActive(-1)
    if (focusButton) buttonRef.current?.focus()
  }

  const run = (index: number) => {
    if (index < 0 || items[index]?.disabled) return
    close()
    onAction(index)
  }

  // The menu mounts only while open, possibly a render later (inside a portal): focus it then.
  const menuRef = useCallback((element: HTMLDivElement | null) => {
    element?.focus({ preventScroll: true })
  }, [])

  const buttonProps = {
    id: ids.button,
    ref: buttonRef,
    type: 'button' as const,
    'aria-haspopup': 'menu' as const,
    'aria-expanded': open,
    'aria-controls': open ? ids.menu : undefined,
    onMouseDown: (event: { preventDefault: () => void }) => {
      if (open) event.preventDefault()
    },
    onClick: () => (open ? close() : openAt(-1)),
    onKeyDown: (event: KeyboardEvent) => {
      if (event.key === 'ArrowDown' || event.key === 'Enter' || event.key === ' ') {
        event.preventDefault()
        openAt(firstEnabled(items))
      } else if (event.key === 'ArrowUp') {
        event.preventDefault()
        openAt(lastEnabled(items))
      }
    },
  }

  const menuProps = {
    id: ids.menu,
    ref: menuRef,
    role: 'menu' as const,
    tabIndex: -1,
    'aria-labelledby': ids.button,
    'aria-activedescendant': active >= 0 ? itemId(active) : undefined,
    onBlur: (event: FocusEvent) => {
      const next = event.relatedTarget
      if (next instanceof Node && (event.currentTarget.contains(next) || buttonRef.current?.contains(next))) return
      close(false)
    },
    onKeyDown: (event: KeyboardEvent) => {
      switch (event.key) {
        case 'ArrowDown':
          setActive(stepEnabled(items, active, 1, true))
          break
        case 'ArrowUp':
          setActive(stepEnabled(items, active, -1, true))
          break
        case 'Home':
        case 'PageUp':
          setActive(firstEnabled(items))
          break
        case 'End':
        case 'PageDown':
          setActive(lastEnabled(items))
          break
        case 'Enter':
        case ' ':
          run(active)
          break
        case 'Escape':
          event.stopPropagation()
          close()
          break
        case 'Tab':
          close(false)
          focusFrom(buttonRef.current, event.shiftKey ? -1 : 1)
          break
        default:
          if (isTypeaheadKey(event)) {
            const found = typeahead(event.key, items.map((item) => item.label), items, active)
            if (found !== -1) setActive(found)
            break
          }
          return
      }
      event.preventDefault()
    },
  }

  const itemProps = (index: number) => {
    const disabled = Boolean(items[index]?.disabled)
    return {
      id: itemId(index),
      role: 'menuitem' as const,
      tabIndex: -1,
      'aria-disabled': disabled || undefined,
      'data-focus': index === active ? '' : undefined,
      'data-disabled': disabled ? '' : undefined,
      onMouseMove: () => {
        if (!disabled && index !== active) setActive(index)
      },
      onMouseDown: (event: { preventDefault: () => void }) => event.preventDefault(),
      onClick: () => run(index),
    }
  }

  return { open, active, buttonRef, buttonProps, menuProps, itemProps }
}
