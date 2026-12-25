import type { ReactNode } from 'react'

export interface ChipOption<V extends string> {
  value: V
  label: ReactNode
  disabled?: boolean
}

interface ChipGroupBase<V extends string> {
  /** Visible group name (fieldset legend), e.g. "Amenities". */
  legend: ReactNode
  options: readonly ChipOption<V>[]
  hint?: ReactNode
  error?: ReactNode
  disabled?: boolean
  className?: string
}

/** Pick any number, e.g. amenities. Each chip is a toggle button (aria-pressed). */
export interface ChipMultiSelectProps<V extends string> extends ChipGroupBase<V> {
  value: readonly V[]
  onChange: (value: V[]) => void
}

/** Pick exactly one, e.g. type of place. A radio group with arrow-key movement. */
export interface ChipSingleSelectProps<V extends string> extends ChipGroupBase<V> {
  value: V | null
  onChange: (value: V) => void
}
