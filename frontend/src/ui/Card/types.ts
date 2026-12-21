import type { ElementType, HTMLAttributes, ReactNode } from 'react'

/**
 * - raised: ink outline with the hard drop shadow (main content cards).
 * - flat: ink outline only (side cards, list containers).
 * - dashed: dashed outline (empty states, add tiles, "next step" panels).
 * - highlight: sage fill and outline (a finished step, "Your rooms are on sale").
 */
export type CardVariant = 'raised' | 'flat' | 'dashed' | 'highlight'

export type CardPadding = 'none' | 'sm' | 'md' | 'lg'

export interface CardProps extends HTMLAttributes<HTMLElement> {
  variant?: CardVariant
  padding?: CardPadding
  /** Element to render: section, article, li, form… Defaults to div. */
  as?: ElementType
  children?: ReactNode
}
