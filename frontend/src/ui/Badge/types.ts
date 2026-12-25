import type { HTMLAttributes, ReactNode } from 'react'

/** Colour family of a badge. Status-to-tone maps live in config/reference.ts, never in components. */
export type BadgeTone = 'neutral' | 'outline' | 'success' | 'warning' | 'danger' | 'ink'

export interface BadgeProps extends HTMLAttributes<HTMLSpanElement> {
  tone?: BadgeTone
  /** large: page-level status next to a title. */
  size?: 'sm' | 'lg'
  children: ReactNode
}

export interface CountBadgeProps {
  /** Hidden when zero or less. */
  count: number
  /** Accessible text, e.g. "4 waiting". The number alone is hidden from screen readers. */
  label: string
  className?: string
}
