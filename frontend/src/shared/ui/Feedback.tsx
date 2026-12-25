import type { ReactNode } from 'react'

export interface SkeletonProps {
  /** Size and shape only, e.g. `aspect-[4/3] rounded-field` or `h-4 w-2/3 rounded-full`. */
  className?: string
}

/** A grey pulsing block where content will load. Hidden from screen readers; mark the container `aria-busy`. */
export function Skeleton({ className }: SkeletonProps) {
  return <span aria-hidden="true" className={`block animate-pulse bg-hover ${className ?? ''}`} />
}

export interface EmptyStateProps {
  children: ReactNode
  /** A next step, such as a Try again button. */
  action?: ReactNode
  /** `li` inside a list; `div` elsewhere. */
  as?: 'div' | 'li'
  /** `alert` when the message reports a failure, so screen readers announce it. */
  role?: 'alert'
}

/** The message shown in place of content: nothing to list yet, or a failed load. */
export function EmptyState({ children, action, as: Tag = 'div', role }: EmptyStateProps) {
  return (
    <Tag role={role} className="flex flex-wrap items-center gap-3 px-6 py-7 text-body">
      {children}
      {action}
    </Tag>
  )
}
