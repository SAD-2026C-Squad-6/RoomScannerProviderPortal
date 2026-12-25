import { cx } from '@/utils/cx'

import { controlStyles, fieldStyles } from './Field.styles'
import { FormField } from './FormField'
import type { TextFieldProps, TextInputProps } from './types'

/** A bare styled input, for controls that bring their own label (search boxes, table cells). */
export function TextInput({ size = 'md', invalid, className, ...rest }: TextInputProps) {
  return <input className={cx(controlStyles(size), className)} aria-invalid={invalid || undefined} {...rest} />
}

/** A labelled text input. */
export function TextField({ label, hint, error, optional, className, size = 'md', endAdornment, id, ...input }: TextFieldProps) {
  return (
    <FormField id={id} label={label} hint={hint} error={error} optional={optional} className={className}>
      {(control) =>
        endAdornment ? (
          <span className={fieldStyles.adornmentWrap}>
            <input className={cx(controlStyles(size), fieldStyles.withAdornment)} {...control} {...input} />
            <span className={fieldStyles.adornment}>{endAdornment}</span>
          </span>
        ) : (
          <input className={controlStyles(size)} {...control} {...input} />
        )
      }
    </FormField>
  )
}
