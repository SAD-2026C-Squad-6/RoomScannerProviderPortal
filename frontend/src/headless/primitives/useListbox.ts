import { useEffect, useId, useRef, useState, type FocusEvent, type KeyboardEvent, type MouseEvent } from 'react'

import { focusFrom } from './focusable'
import { firstEnabled, isTypeaheadKey, lastEnabled, stepEnabled, useTypeahead } from './listNavigation'

export interface ListboxItem<V> {
  value: V
  label: string
  disabled?: boolean
}

export interface UseListboxOptions<V> {
  options: readonly ListboxItem<V>[]
  value: V
  onChange: (value: V) => void
  isEqual?: (a: V, b: V) => boolean
  disabled?: boolean
}

/**
 * A button that opens a list of options (WAI-ARIA listbox pattern, select-only). The list takes
 * focus while open: arrows, Home/End, type-ahead, Enter/Space to pick, Escape to close, Tab to
 * close and move on. Disabled options are skipped. Focus returns to the button after a choice.
 */
export function useListbox<V>({ options, value, onChange, isEqual = Object.is, disabled = false }: UseListboxOptions<V>) {
  const baseId = useId()
  const ids = { button: `${baseId}button`, list: `${baseId}list`, label: `${baseId}label` }
  const optionId = (index: number) => `${baseId}option-${index}`
  const buttonRef = useRef<HTMLButtonElement>(null)
  const listRef = useRef<HTMLDivElement>(null)
  const [open, setOpen] = useState(false)
  const [active, setActive] = useState(-1)
  const typeahead = useTypeahead()
  const selectedIndex = options.findIndex((option) => isEqual(option.value, value))

  const openWith = (fallback: 'first' | 'last') => {
    const selectable = selectedIndex !== -1 && !options[selectedIndex]?.disabled
    setActive(selectable ? selectedIndex : fallback === 'first' ? firstEnabled(options) : lastEnabled(options))
    setOpen(true)
  }

  const close = (focusButton = true) => {
    setOpen(false)
    setActive(-1)
    if (focusButton) buttonRef.current?.focus()
  }

  const choose = (index: number) => {
    const option = options[index]
    if (!option || option.disabled) return
    onChange(option.value)
    close()
  }

  useEffect(() => {
    if (open) listRef.current?.focus({ preventScroll: true })
  }, [open])

  useEffect(() => {
    if (open && active >= 0) document.getElementById(`${baseId}option-${active}`)?.scrollIntoView?.({ block: 'nearest' })
  }, [open, active, baseId])

  const buttonProps = {
    id: ids.button,
    ref: buttonRef,
    type: 'button' as const,
    disabled,
    'aria-haspopup': 'listbox' as const,
    'aria-expanded': open,
    'aria-controls': open ? ids.list : undefined,
    // While open the list holds focus; keep it there so the click below closes instead of reopening.
    onMouseDown: (event: MouseEvent) => {
      if (open) event.preventDefault()
    },
    onClick: () => (open ? close() : openWith('first')),
    onKeyDown: (event: KeyboardEvent) => {
      if (event.key === 'ArrowDown' || event.key === 'Enter' || event.key === ' ') {
        event.preventDefault()
        openWith('first')
      } else if (event.key === 'ArrowUp') {
        event.preventDefault()
        openWith('last')
      }
    },
  }

  const listProps = {
    id: ids.list,
    ref: listRef,
    role: 'listbox' as const,
    tabIndex: 0,
    'aria-labelledby': ids.button,
    'aria-activedescendant': active >= 0 ? optionId(active) : undefined,
    onBlur: (event: FocusEvent) => {
      const next = event.relatedTarget
      if (next instanceof Node && (event.currentTarget.contains(next) || buttonRef.current?.contains(next))) return
      close(false)
    },
    onKeyDown: (event: KeyboardEvent) => {
      switch (event.key) {
        case 'ArrowDown':
          setActive(stepEnabled(options, active, 1))
          break
        case 'ArrowUp':
          setActive(stepEnabled(options, active, -1))
          break
        case 'Home':
        case 'PageUp':
          setActive(firstEnabled(options))
          break
        case 'End':
        case 'PageDown':
          setActive(lastEnabled(options))
          break
        case 'Enter':
        case ' ':
          choose(active)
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
            const found = typeahead(event.key, options.map((option) => option.label), options, active)
            if (found !== -1) setActive(found)
            break
          }
          return
      }
      event.preventDefault()
    },
  }

  const optionProps = (index: number) => {
    const option = options[index]
    const isDisabled = Boolean(option?.disabled)
    return {
      id: optionId(index),
      role: 'option' as const,
      'aria-selected': index === selectedIndex,
      'aria-disabled': isDisabled || undefined,
      'data-focus': index === active ? '' : undefined,
      'data-selected': index === selectedIndex ? '' : undefined,
      'data-disabled': isDisabled ? '' : undefined,
      onMouseMove: () => {
        if (!isDisabled && index !== active) setActive(index)
      },
      onMouseDown: (event: MouseEvent) => event.preventDefault(),
      onClick: () => choose(index),
    }
  }

  return { open, active, selectedIndex, ids, buttonRef, buttonProps, listProps, optionProps }
}
