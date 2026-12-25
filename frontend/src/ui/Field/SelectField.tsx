import { selectStyles } from './Field.styles'
import { FormField } from './FormField'
import type { SelectFieldProps } from './types'

/** A labelled native select: short fixed lists (room type, city, branch). */
export function SelectField({ label, hint, error, optional, className, size = 'md', id, children, ...select }: SelectFieldProps) {
  return (
    <FormField id={id} label={label} hint={hint} error={error} optional={optional} className={className}>
      {(control) => (
        <select className={selectStyles(size)} {...control} {...select}>
          {children}
        </select>
      )}
    </FormField>
  )
}
