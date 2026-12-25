import { cx } from '@/utils/cx'

import { fieldStyles } from './Field.styles'
import type { CheckboxProps } from './types'

/** A checkbox with its label on the right. */
export function Checkbox({ label, className, ...input }: CheckboxProps) {
  return (
    <label className={cx(fieldStyles.checkboxRow, className)}>
      <input type="checkbox" className={fieldStyles.checkbox} {...input} />
      {label}
    </label>
  )
}
