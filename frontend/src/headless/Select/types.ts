import type { ReactNode } from 'react'

export interface SelectOption<V> {
  value: V
  label: string
  /** Secondary text on the right, e.g. "3 rooms". */
  description?: string
  disabled?: boolean
}

export interface SelectOptionState {
  selected: boolean
  focus: boolean
}

export interface SelectProps<V> {
  value: V
  onChange: (value: V) => void
  options: readonly SelectOption<V>[]
  /** "Branch". Inside the pill for the pill variant; above the control for the field variant. */
  label: string
  /**
   * pill: the design's filter button ("Branch  All branches ▾") with a floating menu.
   * field: a form control with its label above.
   */
  variant?: 'pill' | 'field'
  /** Field variant: keep the label for screen readers only (a picker in a table row). */
  hideLabel?: boolean
  /** Shown when no option matches the value. */
  placeholder?: string
  disabled?: boolean
  /** Page-specific option rendering; the default shows label and description. */
  renderOption?: (option: SelectOption<V>, state: SelectOptionState) => ReactNode
  /** Which side of the button the menu lines up with. */
  align?: 'left' | 'right'
  className?: string
  /** Equality for object values. Defaults to ===. */
  isEqual?: (a: V, b: V) => boolean
}
