import { useId } from 'react'

import { cx } from '@/utils/cx'

import { chipGroupStyles as s } from './ChipGroup.styles'
import type { ChipGroupProps } from './types'
import { useChipGroup } from './useChipGroup'

/**
 * Toggle chips for a multi-select over a fixed set (amenities, service filters). Each chip is a
 * toggle button (`aria-pressed`): filled when on, outlined when off. Works with keyboard and
 * screen readers without a form.
 */
export function ChipGroup({ label, hideLabel, options, value, onChange, disabled, hint, renderChip, className }: ChipGroupProps) {
  const labelId = useId()
  const hintId = useId()
  const { chips, getChipProps } = useChipGroup({ options, value, onChange, disabled })

  return (
    <div className={cx(s.root, className)}>
      <span id={labelId} className={hideLabel ? s.srOnly : s.label}>
        {label}
      </span>
      <div role="group" aria-labelledby={labelId} aria-describedby={hint ? hintId : undefined} className={s.list}>
        {chips.map((chip) => (
          <button key={chip.option.value} {...getChipProps(chip)} className={cx(s.chip, chip.selected ? s.chipOn : s.chipOff)}>
            {renderChip ? renderChip(chip) : chip.option.label}
          </button>
        ))}
      </div>
      {hint && (
        <p id={hintId} className={s.hint}>
          {hint}
        </p>
      )}
    </div>
  )
}
