import { useRef, type KeyboardEvent } from 'react'

import { firstEnabled, stepEnabled } from './listNavigation'

export interface RadioItem<V> {
  value: V
  disabled?: boolean
}

export interface UseRadioGroupOptions<V> {
  options: readonly RadioItem<V>[]
  value: V | null
  onChange: (value: V) => void
  disabled?: boolean
}

/**
 * A radio group made of buttons (WAI-ARIA radio group pattern). One Tab stop: the checked radio,
 * or the first enabled one. Arrow keys move and check, wrapping round and skipping disabled ones.
 */
export function useRadioGroup<V>({ options, value, onChange, disabled = false }: UseRadioGroupOptions<V>) {
  const refs = useRef<(HTMLButtonElement | null)[]>([])
  const items = options.map((option) => ({ disabled: disabled || option.disabled }))
  const checkedIndex = options.findIndex((option) => Object.is(option.value, value))
  const tabStop = checkedIndex !== -1 && !items[checkedIndex]?.disabled ? checkedIndex : firstEnabled(items)

  const radioProps = (index: number) => {
    const option = options[index]
    const isDisabled = Boolean(items[index]?.disabled)
    const checked = index === checkedIndex
    return {
      ref: (element: HTMLButtonElement | null) => {
        refs.current[index] = element
      },
      type: 'button' as const,
      role: 'radio' as const,
      'aria-checked': checked,
      tabIndex: index === tabStop ? 0 : -1,
      disabled: isDisabled,
      'data-checked': checked ? '' : undefined,
      'data-disabled': isDisabled ? '' : undefined,
      onClick: () => {
        if (option && !isDisabled) onChange(option.value)
      },
      onKeyDown: (event: KeyboardEvent) => {
        const dir = event.key === 'ArrowRight' || event.key === 'ArrowDown' ? 1 : event.key === 'ArrowLeft' || event.key === 'ArrowUp' ? -1 : 0
        if (dir === 0) return
        event.preventDefault()
        const next = stepEnabled(items, index, dir, true)
        const nextOption = options[next]
        if (next === index || !nextOption) return
        refs.current[next]?.focus()
        onChange(nextOption.value)
      },
    }
  }

  return { radioProps }
}
