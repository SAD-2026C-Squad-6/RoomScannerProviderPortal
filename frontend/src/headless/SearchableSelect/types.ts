import type { ReactNode } from 'react'

import type { SelectOption } from '../Select'

export interface SearchableOption<V> extends SelectOption<V> {
  /** Extra words that should match, e.g. a country's dial code or ISO code. */
  keywords?: string
}

export interface SearchableSelectProps<V> {
  value: V | null
  onChange: (value: V | null) => void
  options: readonly SearchableOption<V>[]
  label: string
  hint?: ReactNode
  error?: ReactNode
  placeholder?: string
  /** Shown when the typed text matches nothing. */
  emptyText?: string
  /** md for app forms, lg for sign-up forms. */
  size?: 'md' | 'lg'
  disabled?: boolean
  /** Fixed id for the input, e.g. to target it from an error summary. */
  id?: string
  className?: string
  renderOption?: (option: SearchableOption<V>, state: { selected: boolean; focus: boolean }) => ReactNode
  /** Cap on rendered matches so long lists stay fast; typing narrows the rest. */
  maxResults?: number
}
