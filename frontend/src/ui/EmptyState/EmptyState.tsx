import { cx } from '@/utils/cx'

import { emptyStateStyles } from './EmptyState.styles'
import type { EmptyStateProps } from './types'

/** Says why a list is empty and what to do next (Nielsen #10, help in context). */
export function EmptyState({ title, description, action, variant = 'card', className }: EmptyStateProps) {
  return (
    <div className={cx(emptyStateStyles[variant], className)}>
      <p className={emptyStateStyles.title}>{title}</p>
      {description && <p className={emptyStateStyles.description}>{description}</p>}
      {action}
    </div>
  )
}
