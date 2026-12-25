import { useId } from 'react'

import { cx } from '@/utils/cx'

import { fieldStyles } from './Field.styles'
import type { FormFieldProps } from './types'

/**
 * Label + control + hint + error, wired together for assistive technology: the control gets the
 * label (htmlFor), aria-invalid when there is an error, and aria-describedby for hint and error.
 */
export function FormField({ id, label, hint, error, optional, className, children }: FormFieldProps) {
  const generated = useId()
  const controlId = id ?? generated
  const hintId = hint ? `${controlId}-hint` : undefined
  const errorId = error ? `${controlId}-error` : undefined
  const describedBy = [errorId, hintId].filter(Boolean).join(' ') || undefined

  return (
    <div className={cx(fieldStyles.root, className)}>
      <label htmlFor={controlId} className={fieldStyles.label}>
        {label}
        {optional && <span className={fieldStyles.optional}> (optional)</span>}
      </label>
      {children({ id: controlId, 'aria-invalid': error ? true : undefined, 'aria-describedby': describedBy })}
      {error && (
        <p id={errorId} className={fieldStyles.error}>
          {error}
        </p>
      )}
      {hint && (
        <p id={hintId} className={fieldStyles.hint}>
          {hint}
        </p>
      )}
    </div>
  )
}
