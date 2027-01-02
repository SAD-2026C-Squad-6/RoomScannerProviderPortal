import { useId } from 'react'

import { cx } from '@/utils/cx'

import { useRadioGroup } from '../primitives'
import { chipStyles } from './ChipGroup.styles'
import type { ChipSingleSelectProps } from './types'

/** One choice shown as chips (type of place), with radio semantics and arrow keys (primitives/useRadioGroup). */
export function ChipSingleSelect<V extends string>({ legend, options, value, onChange, hint, error, disabled, className }: ChipSingleSelectProps<V>) {
  const id = useId()
  const describedBy = [error && `${id}-error`, hint && `${id}-hint`].filter(Boolean).join(' ') || undefined
  const { radioProps } = useRadioGroup({ options, value, onChange, disabled })

  return (
    <div
      role="radiogroup"
      aria-labelledby={`${id}-label`}
      aria-describedby={describedBy}
      aria-invalid={error ? true : undefined}
      aria-disabled={disabled || undefined}
      className={cx(chipStyles.fieldset, className)}
    >
      <div id={`${id}-label`} className={cx(chipStyles.legend, 'block')}>
        {legend}
      </div>
      <div className={chipStyles.row}>
        {options.map((option, index) => (
          <button key={option.value} {...radioProps(index)} className={cx(chipStyles.chip, 'inline-flex items-center')}>
            {option.label}
          </button>
        ))}
      </div>
      {error && (
        <p id={`${id}-error`} className={chipStyles.error}>
          {error}
        </p>
      )}
      {hint && (
        <p id={`${id}-hint`} className={chipStyles.hint}>
          {hint}
        </p>
      )}
    </div>
  )
}
