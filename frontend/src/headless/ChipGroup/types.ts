import type { ReactNode } from 'react'

export interface ChipOption {
  value: string
  label: string
}

export interface ChipState {
  option: ChipOption
  selected: boolean
  disabled: boolean
}

export interface ChipGroupProps {
  /** Visible group label. */
  label: string
  /** Hide the label visually but keep it for screen readers. */
  hideLabel?: boolean
  options: readonly ChipOption[]
  /** Selected values (controlled). */
  value: readonly string[]
  onChange: (value: string[]) => void
  disabled?: boolean
  /** Optional help text under the chips. */
  hint?: ReactNode
  /** Custom chip content; the default shows a check mark and the label. */
  renderChip?: (state: ChipState) => ReactNode
  className?: string
}
