import { useMemo } from 'react'

import type { SelectOption } from './types'

/** Finds the option for the current value, so the button can show its label. */
export function useSelect<V>(options: readonly SelectOption<V>[], value: V, isEqual: (a: V, b: V) => boolean = Object.is) {
  return useMemo(() => {
    const selected = options.find((option) => isEqual(option.value, value)) ?? null
    return { selected, selectedLabel: selected?.label ?? null }
  }, [options, value, isEqual])
}
