import type { ReactNode } from 'react'

export interface EmptyStateProps {
  title: ReactNode
  /** What to do next: "Add one so guests can book this branch." */
  description?: ReactNode
  action?: ReactNode
  /** card: dashed card on its own. inline: plain text inside an existing card or list. */
  variant?: 'card' | 'inline'
  className?: string
}
