import { useCallback, useMemo } from 'react'

import type { ChipOption, ChipState } from './types'

export interface UseChipGroupOptions {
  options: readonly ChipOption[]
  value: readonly string[]
  onChange: (value: string[]) => void
  disabled?: boolean
}

/**
 * Multi-select over a fixed set of options. Toggling keeps the options' order in the emitted
 * value, so the same selection always produces the same array.
 */
export function useChipGroup({ options, value, onChange, disabled = false }: UseChipGroupOptions) {
  const selected = useMemo(() => new Set(value), [value])

  const toggle = useCallback(
    (optionValue: string) => {
      if (disabled) return
      const next = new Set(selected)
      if (next.has(optionValue)) next.delete(optionValue)
      else next.add(optionValue)
      onChange(options.map((option) => option.value).filter((v) => next.has(v)))
    },
    [disabled, onChange, options, selected],
  )

  const chips: ChipState[] = options.map((option) => ({ option, selected: selected.has(option.value), disabled }))

  return {
    chips,
    toggle,
    selectedCount: chips.filter((chip) => chip.selected).length,
    getChipProps: (chip: ChipState) => ({
      type: 'button' as const,
      'aria-pressed': chip.selected,
      disabled: chip.disabled,
      onClick: () => toggle(chip.option.value),
    }),
  }
}
