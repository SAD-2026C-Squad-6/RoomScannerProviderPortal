import type { ElementType, ReactNode } from 'react'

export interface PageHeaderProps {
  title: ReactNode
  /** Small line above the title: "Thursday 10 December, Sunrise Da Lat". */
  eyebrow?: ReactNode
  /** Line under the title. */
  description?: ReactNode
  /** Slot above everything, e.g. an "All rooms" back link. */
  back?: ReactNode
  /** Controls on the right: filters, primary actions. Wrap under the title on narrow screens. */
  actions?: ReactNode
  /** display: page titles. hero: the large sign-in and dashboard headlines. */
  size?: 'display' | 'hero'
  className?: string
}

export type HeadingSize = 'lg' | 'md' | 'sm'

export interface HeadingProps {
  as?: ElementType
  /** lg 28 px section titles, md 20 px panel titles, sm 17 px card titles. */
  size?: HeadingSize
  id?: string
  className?: string
  children: ReactNode
}
