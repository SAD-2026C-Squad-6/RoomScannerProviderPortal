import { useId } from 'react'

import { cx } from '@/utils/cx'

import { chipStyles } from './ChipGroup.styles'
import type { ChipMultiSelectProps } from './types'

/** Toggle chips for a set of values (amenities). The order of `options` is kept in the result. */
export function ChipMultiSelect<V extends string>({ legend, options, value, onChange, hint, error, disabled, className }: ChipMultiSelectProps<V>) {
  const id = useId()
  const describedBy = [error && `${id}-error`, hint && `${id}-hint`].filter(Boolean).join(' ') || undefined
  const selected = new Set(value)

  const toggle = (option: V) => {
    const next = new Set(selected)
    if (next.has(option)) next.delete(option)
    else next.add(option)
    onChange(options.map((entry) => entry.value).filter((entry) => next.has(entry)))
  }

  return (
    <fieldset className={cx(chipStyles.fieldset, className)} aria-describedby={describedBy} disabled={disabled}>
      <legend className={chipStyles.legend}>{legend}</legend>
      <div className={chipStyles.row}>
        {options.map((option) => (
          <button
            key={option.value}
            type="button"
            className={chipStyles.chip}
            aria-pressed={selected.has(option.value)}
            disabled={option.disabled}
            onClick={() => toggle(option.value)}
          >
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
    </fieldset>
  )
}
