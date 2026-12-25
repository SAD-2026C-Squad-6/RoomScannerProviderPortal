import { fieldStyles } from './Field.styles'
import { FormField } from './FormField'
import type { TextAreaFieldProps } from './types'

/** A labelled multi-line input, e.g. a reason for the guest. */
export function TextAreaField({ label, hint, error, optional, className, id, rows = 3, ...textarea }: TextAreaFieldProps) {
  return (
    <FormField id={id} label={label} hint={hint} error={error} optional={optional} className={className}>
      {(control) => <textarea className={fieldStyles.textarea} rows={rows} {...control} {...textarea} />}
    </FormField>
  )
}
