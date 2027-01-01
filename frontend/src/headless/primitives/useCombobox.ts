import { useEffect, useId, useRef, useState, type ChangeEvent, type FocusEvent, type KeyboardEvent, type MouseEvent } from 'react'

import { firstEnabled, lastEnabled, stepEnabled } from './listNavigation'

export interface ComboboxItem<V> {
  value: V
  disabled?: boolean
}

export interface UseComboboxOptions<V> {
  value: V | null
  onChange: (value: V | null) => void
  /** The options currently shown (already filtered by the query). */
  options: readonly ComboboxItem<V>[]
  /** Text the input shows for a value when the user is not typing. */
  displayValue: (value: V | null) => string
  /** The typed text, for filtering. */
  onQueryChange: (query: string) => void
  /** Called whenever the list closes, e.g. to clear the query. */
  onClose?: () => void
  isEqual?: (a: V, b: V) => boolean
}

/**
 * A text input that filters a list (WAI-ARIA combobox pattern, list autocomplete). Typing opens the
 * list and highlights the first match; arrows move, Enter or Tab picks the highlighted option,
 * Escape and leaving the field close it and put back the chosen value's text. Emptying the input
 * clears the value. Focus stays in the input throughout (aria-activedescendant).
 */
export function useCombobox<V>({ value, onChange, options, displayValue, onQueryChange, onClose, isEqual = Object.is }: UseComboboxOptions<V>) {
  const baseId = useId()
  const listId = `${baseId}list`
  const optionId = (index: number) => `${baseId}option-${index}`
  const inputRef = useRef<HTMLInputElement>(null)
  const buttonRef = useRef<HTMLButtonElement>(null)
  const listRef = useRef<HTMLDivElement>(null)
  const [open, setOpen] = useState(false)
  // -1: nothing chosen with the arrows yet, so the first enabled option counts as highlighted.
  const [active, setActive] = useState(-1)
  const [typed, setTyped] = useState<string | null>(null)

  const effectiveActive = active >= 0 && active < options.length ? active : firstEnabled(options)
  const selectedIndex = value === null ? -1 : options.findIndex((option) => isEqual(option.value, value))

  const openList = () => {
    setActive(selectedIndex)
    setOpen(true)
  }

  const closeList = () => {
    if (!open && typed === null) return
    setOpen(false)
    setActive(-1)
    setTyped(null)
    onClose?.()
  }

  const choose = (index: number) => {
    const option = options[index]
    if (!option || option.disabled) return
    onChange(option.value)
    setOpen(false)
    setActive(-1)
    setTyped(null)
    onClose?.()
  }

  useEffect(() => {
    if (open && effectiveActive >= 0) document.getElementById(`${baseId}option-${effectiveActive}`)?.scrollIntoView?.({ block: 'nearest' })
  }, [open, effectiveActive, baseId])

  const leavingTo = (next: EventTarget | null) =>
    next instanceof Node && (listRef.current?.contains(next) || buttonRef.current?.contains(next) || inputRef.current === next)

  const inputProps = {
    ref: inputRef,
    role: 'combobox' as const,
    'aria-expanded': open,
    'aria-controls': open ? listId : undefined,
    'aria-autocomplete': 'list' as const,
    'aria-activedescendant': open && effectiveActive >= 0 ? optionId(effectiveActive) : undefined,
    autoComplete: 'off',
    value: typed ?? displayValue(value),
    onChange: (event: ChangeEvent<HTMLInputElement>) => {
      const text = event.target.value
      setTyped(text)
      onQueryChange(text)
      setActive(-1)
      setOpen(true)
      if (text === '' && value !== null) onChange(null)
    },
    onBlur: (event: FocusEvent) => {
      if (!leavingTo(event.relatedTarget)) closeList()
    },
    onKeyDown: (event: KeyboardEvent) => {
      switch (event.key) {
        case 'ArrowDown':
          if (open) setActive(stepEnabled(options, effectiveActive, 1))
          else openList()
          break
        case 'ArrowUp':
          if (open) setActive(stepEnabled(options, effectiveActive, -1))
          else {
            setActive(selectedIndex === -1 ? lastEnabled(options) : selectedIndex)
            setOpen(true)
          }
          break
        case 'Enter':
          if (!open || effectiveActive < 0) return
          choose(effectiveActive)
          break
        case 'Escape':
          if (!open && typed === null) return
          event.stopPropagation()
          closeList()
          break
        case 'Tab':
          if (open && effectiveActive >= 0 && (typed !== null || active >= 0)) choose(effectiveActive)
          else closeList()
          return
        default:
          return
      }
      event.preventDefault()
    },
  }

  const buttonProps = {
    ref: buttonRef,
    type: 'button' as const,
    tabIndex: -1,
    'aria-expanded': open,
    'aria-controls': open ? listId : undefined,
    // Keep focus in the input.
    onMouseDown: (event: MouseEvent) => event.preventDefault(),
    onClick: () => {
      if (open) closeList()
      else {
        onQueryChange('')
        openList()
      }
      inputRef.current?.focus()
    },
  }

  const listProps = { id: listId, ref: listRef, role: 'listbox' as const }

  const optionProps = (index: number) => {
    const option = options[index]
    const isDisabled = Boolean(option?.disabled)
    return {
      id: optionId(index),
      role: 'option' as const,
      'aria-selected': index === selectedIndex,
      'aria-disabled': isDisabled || undefined,
      'data-focus': index === effectiveActive ? '' : undefined,
      'data-selected': index === selectedIndex ? '' : undefined,
      'data-disabled': isDisabled ? '' : undefined,
      onMouseMove: () => {
        if (!isDisabled && index !== active) setActive(index)
      },
      onMouseDown: (event: MouseEvent) => event.preventDefault(),
      onClick: () => choose(index),
    }
  }

  return { open, active: effectiveActive, selectedIndex, inputProps, buttonProps, listProps, optionProps }
}
