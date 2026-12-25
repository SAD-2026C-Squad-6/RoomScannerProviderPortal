import { cx } from '@/utils/cx'

import { spinnerStyles } from './Spinner.styles'
import type { SpinnerProps } from './types'

/** A small rotating ring in the current text colour. */
export function Spinner({ size = 16, className, label }: SpinnerProps) {
  return (
    <svg
      className={cx(spinnerStyles.root, className)}
      width={size}
      height={size}
      viewBox="0 0 24 24"
      fill="none"
      role={label ? 'img' : undefined}
      aria-label={label || undefined}
      aria-hidden={label ? undefined : true}
    >
      <circle className={spinnerStyles.track} cx="12" cy="12" r="9" stroke="currentColor" strokeWidth="3" />
      <path className={spinnerStyles.head} d="M21 12a9 9 0 0 0-9-9" stroke="currentColor" strokeWidth="3" strokeLinecap="round" />
    </svg>
  )
}
