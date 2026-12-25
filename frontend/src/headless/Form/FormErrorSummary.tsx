import type { ReactNode } from 'react'

import { cx } from '@/utils/cx'

import { formStyles } from './Form.styles'

export interface FormErrorSummaryProps {
  /** Number of fields to fix; the summary shows when it is above zero. */
  count: number
  /** What fixing them allows, e.g. "save this room" → "Fix 2 fields to save this room." */
  goal: string
  /** A failure for the form as a whole, shown instead of the count when there is one. */
  message?: ReactNode
  className?: string
}

/**
 * The red line above a form after a failed submit (design "Errors" artboard): it counts the fields
 * to fix, while each message stays under its own field.
 */
export function FormErrorSummary({ count, goal, message, className }: FormErrorSummaryProps) {
  if (!message && count === 0) return null
  return (
    <div role="alert" className={cx(formStyles.summary, className)}>
      {message ? (
        <p className={formStyles.summaryText}>{message}</p>
      ) : (
        <p className={formStyles.summaryText}>
          <strong>{`Fix ${count} ${count === 1 ? 'field' : 'fields'} to ${goal}.`}</strong>
        </p>
      )}
    </div>
  )
}
