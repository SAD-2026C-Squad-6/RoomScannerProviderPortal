import { cx } from '@/utils/cx'

import { badgeStyles } from './Badge.styles'
import type { BadgeProps, CountBadgeProps } from './types'

/** A small status pill: "Waiting", "Confirmed", "−10%". */
export function Badge({ tone = 'neutral', size = 'sm', className, children, ...rest }: BadgeProps) {
  return (
    <span className={cx(badgeStyles.base, badgeStyles[size], badgeStyles.tones[tone], className)} {...rest}>
      {children}
    </span>
  )
}

/** The sage number bubble next to a nav item ("Bookings 4"). */
export function CountBadge({ count, label, className }: CountBadgeProps) {
  if (count <= 0) return null
  return (
    <span className={cx(badgeStyles.count, className)}>
      <span aria-hidden="true">{count}</span>
      <span className="sr-only">{label}</span>
    </span>
  )
}
