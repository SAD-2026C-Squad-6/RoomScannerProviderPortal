import { cx } from '@/utils/cx'

import { statusLineStyles } from './StatusLine.styles'
import type { StatusLineProps } from './types'

/**
 * One line next to the button that caused it: "Saved. Guests see the new details now." Always in
 * the DOM (empty when idle) so screen readers announce changes to it.
 */
export function StatusLine({ tone = 'success', children, action, className }: StatusLineProps) {
  return (
    <p role={tone === 'error' ? 'alert' : 'status'} className={cx(statusLineStyles.base, statusLineStyles.tones[tone], className)}>
      {children}
      {children ? action : null}
    </p>
  )
}
