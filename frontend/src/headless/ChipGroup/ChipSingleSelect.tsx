import { Description, Label, Radio, RadioGroup } from '@headlessui/react'

import { cx } from '@/utils/cx'

import { chipStyles } from './ChipGroup.styles'
import type { ChipSingleSelectProps } from './types'

/** One choice shown as chips (type of place), with radio semantics and arrow keys (Headless UI). */
export function ChipSingleSelect<V extends string>({ legend, options, value, onChange, hint, error, disabled, className }: ChipSingleSelectProps<V>) {
  return (
    <RadioGroup<'div', V | null>
      value={value}
      onChange={(next) => next !== null && onChange(next)} disabled={disabled} className={cx(chipStyles.fieldset, className)} aria-invalid={error ? true : undefined}>
      <Label className={cx(chipStyles.legend, 'block')}>{legend}</Label>
      <div className={chipStyles.row}>
        {options.map((option) => (
          <Radio key={option.value} value={option.value} disabled={option.disabled} className={cx(chipStyles.chip, 'inline-flex items-center')}>
            {option.label}
          </Radio>
        ))}
      </div>
      {error && <Description className={chipStyles.error}>{error}</Description>}
      {hint && <Description className={chipStyles.hint}>{hint}</Description>}
    </RadioGroup>
  )
}
